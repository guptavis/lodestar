package com.lodestar.fetch;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.config.AppProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.configureFor;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SafeHttpClientTest {

    WireMockServer server;

    @BeforeEach
    void startServer() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        configureFor(server.port());
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    @Test
    void sendsConditionalHeadersAndReturnsMetadata() {
        stubFor(get(urlEqualTo("/feed"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/rss+xml")
                        .withHeader("ETag", "\"v1\"")
                        .withHeader("Last-Modified", "Wed, 21 Oct 2015 07:28:00 GMT")
                        .withBody("<rss/>")));

        HttpResult result = client(2_097_152, Duration.ofSeconds(2), true).get(
                url("/feed"),
                Map.of("If-None-Match", "\"v0\"", "If-Modified-Since", "Tue, 20 Oct 2015 07:28:00 GMT"));

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.bodyAsString()).isEqualTo("<rss/>");
        assertThat(result.contentType()).contains("application/rss+xml");
        assertThat(result.etag()).isEqualTo("\"v1\"");
        assertThat(result.lastModified()).contains("21 Oct 2015");
        verify(getRequestedFor(urlEqualTo("/feed"))
                .withHeader("If-None-Match", com.github.tomakehurst.wiremock.client.WireMock.equalTo("\"v0\""))
                .withHeader("If-Modified-Since", com.github.tomakehurst.wiremock.client.WireMock.containing("20 Oct")));
    }

    @Test
    void returns304WithoutABody() {
        stubFor(get(urlEqualTo("/feed")).willReturn(aResponse().withStatus(304)));

        HttpResult result = client(2_097_152, Duration.ofSeconds(2), true)
                .get(url("/feed"), Map.of());

        assertThat(result.status()).isEqualTo(304);
        assertThat(result.body()).isEmpty();
    }

    @Test
    void followsSafeRedirects() {
        stubFor(get(urlEqualTo("/start")).willReturn(aResponse()
                .withStatus(302)
                .withHeader("Location", "/final")));
        stubFor(get(urlEqualTo("/final")).willReturn(aResponse()
                .withStatus(200)
                .withBody("ok")));

        HttpResult result = client(2_097_152, Duration.ofSeconds(2), true)
                .get(url("/start"), Map.of());

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.bodyAsString()).isEqualTo("ok");
        assertThat(result.finalUrl()).endsWith("/final");
    }

    @Test
    void rechecksEveryRedirectTargetWithTheSsrfGuard() {
        stubFor(get(urlEqualTo("/start")).willReturn(aResponse()
                .withStatus(302)
                .withHeader("Location", "/final")));
        stubFor(get(urlEqualTo("/final")).willReturn(aResponse().withStatus(200).withBody("secret")));

        int[] checks = {0};
        SsrfGuard guarding = new SsrfGuard(properties(2_097_152, Duration.ofSeconds(2), true)) {
            @Override
            public void check(String url) {
                checks[0]++;
                if (checks[0] == 2) {
                    throw new FetchException("blocked redirect");
                }
                super.check(url);
            }
        };
        SafeHttpClient client = new SafeHttpClient(guarding,
                properties(2_097_152, Duration.ofSeconds(2), true));

        assertThatThrownBy(() -> client.get(url("/start"), Map.of()))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("blocked redirect");
        assertThat(checks[0]).isEqualTo(2);
    }

    @Test
    void stopsAfterTheMaximumRedirects() {
        stubFor(get(urlEqualTo("/loop")).willReturn(aResponse()
                .withStatus(302)
                .withHeader("Location", "/loop")));

        assertThatThrownBy(() -> client(2_097_152, Duration.ofSeconds(2), true)
                .get(url("/loop"), Map.of()))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("redirects");
    }

    @Test
    void rejectsRedirectWithoutLocation() {
        stubFor(get(urlEqualTo("/missing")).willReturn(aResponse().withStatus(302)));

        assertThatThrownBy(() -> client(2_097_152, Duration.ofSeconds(2), true)
                .get(url("/missing"), Map.of()))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("Location");
    }

    @Test
    void rejectsOversizedResponses() {
        stubFor(get(urlEqualTo("/big")).willReturn(aResponse()
                .withStatus(200)
                .withBody("x".repeat(4096))));

        assertThatThrownBy(() -> client(1024, Duration.ofSeconds(2), true)
                .get(url("/big"), Map.of()))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("size");
    }

    @Test
    void appliesReadTimeouts() {
        stubFor(get(urlEqualTo("/slow")).willReturn(aResponse()
                .withStatus(200)
                .withFixedDelay(1000)
                .withBody("late")));

        assertThatThrownBy(() -> client(2_097_152, Duration.ofMillis(100), true)
                .get(url("/slow"), Map.of()))
                .isInstanceOf(FetchException.class);
    }

    @Test
    void timesOutWhenBodyTricklesPastReadDeadline() throws Exception {
        ExecutorService handlerExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "trickle-body-test");
            thread.setDaemon(true);
            return thread;
        });
        HttpServer raw = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        raw.setExecutor(handlerExecutor);
        raw.createContext("/trickle", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream body = exchange.getResponseBody()) {
                for (int i = 0; i < 20; i++) {
                    body.write('x');
                    body.flush();
                    Thread.sleep(100);
                }
            } catch (IOException ignored) {
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        raw.start();
        try {
            assertThatThrownBy(() -> client(2_097_152, Duration.ofMillis(250), true)
                    .get("http://127.0.0.1:" + raw.getAddress().getPort() + "/trickle", Map.of()))
                    .isInstanceOf(FetchException.class)
                    .hasMessageContaining("timed out");
        } finally {
            raw.stop(0);
            handlerExecutor.shutdownNow();
        }
    }

    @Test
    void stripsSensitiveHeadersOnCrossOriginRedirect() {
        WireMockServer other = new WireMockServer(options().dynamicPort());
        other.start();
        try {
            stubFor(get(urlEqualTo("/start")).willReturn(aResponse()
                    .withStatus(302)
                    .withHeader("Location", other.baseUrl() + "/final")));
            other.stubFor(get(urlEqualTo("/final")).willReturn(aResponse()
                    .withStatus(200)
                    .withBody("ok")));

            HttpResult result = client(2_097_152, Duration.ofSeconds(2), true).get(
                    url("/start"),
                    Map.of("Authorization", "Bearer secret",
                            "Cookie", "session=secret",
                            "Proxy-Authorization", "Basic secret",
                            "X-Trace", "keep"));

            assertThat(result.status()).isEqualTo(200);
            verify(getRequestedFor(urlEqualTo("/start"))
                    .withHeader("Authorization",
                            com.github.tomakehurst.wiremock.client.WireMock.equalTo("Bearer secret")));
            other.verify(getRequestedFor(urlEqualTo("/final"))
                    .withoutHeader("Authorization")
                    .withoutHeader("Cookie")
                    .withoutHeader("Proxy-Authorization")
                    .withHeader("X-Trace",
                            com.github.tomakehurst.wiremock.client.WireMock.equalTo("keep")));
        } finally {
            other.stop();
        }
    }

    @Test
    void decodesBodyUsingContentTypeCharset() {
        byte[] latin1 = new byte[]{'C', 'a', 'f', (byte) 0xE9};
        stubFor(get(urlEqualTo("/latin1")).willReturn(aResponse()
                .withStatus(200)
                .withHeader("Content-Type", "application/rss+xml; charset=ISO-8859-1")
                .withBody(latin1)));

        HttpResult result = client(2_097_152, Duration.ofSeconds(2), true)
                .get(url("/latin1"), Map.of());

        assertThat(result.bodyAsString()).isEqualTo("Café");
    }

    private String url(String path) {
        return server.baseUrl() + path;
    }

    private SafeHttpClient client(int maxBytes, Duration readTimeout, boolean allowPrivate) {
        AppProperties properties = properties(maxBytes, readTimeout, allowPrivate);
        return new SafeHttpClient(new SsrfGuard(properties), properties);
    }

    private AppProperties properties(int maxBytes, Duration readTimeout, boolean allowPrivate) {
        return new AppProperties(
                "http://localhost:3000", 3_600_000L, 90, 40, 20, 7, 25, 500,
                new AppProperties.Fetch(
                        Duration.ofSeconds(2), readTimeout, maxBytes, 5, allowPrivate),
                new AppProperties.DeepSeek("http://localhost:9", "key", "deepseek-flash"),
                new AppProperties.Ollama("http://localhost:11434", "nomic-embed-text"),
                new AppProperties.Embedding("ollama",
                        new AppProperties.Embedding.OpenAi(
                                "https://api.jina.ai/v1", "test-key", "jina-embeddings-v2-base-en")));
    }
}
