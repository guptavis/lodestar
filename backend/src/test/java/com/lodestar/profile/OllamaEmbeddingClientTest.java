package com.lodestar.profile;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.config.AppProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Collections;
import java.util.List;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.configureFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OllamaEmbeddingClientTest {

    WireMockServer server;

    @BeforeEach
    void startServer() {
        server = new WireMockServer(options().dynamicPort().http2PlainDisabled(true));
        server.start();
        configureFor(server.port());
    }

    @AfterEach
    void stopServer() {
        server.stop();
    }

    @Test
    void sendsABatchAndParses768DimensionalVectors() {
        stubFor(post(urlEqualTo("/api/embed"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(embeddingsJson(2, 768))));

        OllamaEmbeddingClient client = new OllamaEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        List<float[]> result = client.embed(List.of("first", "second"));

        assertThat(result).hasSize(2);
        assertThat(result.getFirst()).hasSize(768);
        verify(postRequestedFor(urlEqualTo("/api/embed"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("nomic-embed-text")))
                .withRequestBody(matchingJsonPath("$.input[0]", equalTo("first")))
                .withRequestBody(matchingJsonPath("$.input[1]", equalTo("second"))));
    }

    @Test
    void rejectsWrongVectorDimensions() {
        stubFor(post(urlEqualTo("/api/embed"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(embeddingsJson(1, 3))));

        OllamaEmbeddingClient client = new OllamaEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        assertThatThrownBy(() -> client.embed(List.of("text")))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("768");
    }

    @Test
    void rejectsNullEmbeddingEntries() {
        stubFor(post(urlEqualTo("/api/embed"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"embeddings\":[null]}")));

        OllamaEmbeddingClient client = new OllamaEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        assertThatThrownBy(() -> client.embed(List.of("text")))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("768");
    }

    @Test
    void wrapsProviderFailures() {
        stubFor(post(urlEqualTo("/api/embed"))
                .willReturn(aResponse().withStatus(500)));

        OllamaEmbeddingClient client = new OllamaEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        assertThatThrownBy(() -> client.embed(List.of("text")))
                .isInstanceOf(EmbeddingException.class);
    }

    @Test
    void timesOutSlowResponses() {
        stubFor(post(urlEqualTo("/api/embed"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withFixedDelay(1_000)
                        .withBody(embeddingsJson(1, 768))));

        OllamaEmbeddingClient client = new OllamaEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()),
                Duration.ofSeconds(1), Duration.ofMillis(100));

        assertThatThrownBy(() -> client.embed(List.of("text")))
                .isInstanceOf(EmbeddingException.class);
    }

    private String embeddingsJson(int count, int dimensions) {
        String vector = String.join(",", Collections.nCopies(dimensions, "0.5"));
        String embeddings = String.join(",",
                Collections.nCopies(count, "[" + vector + "]"));
        return "{\"embeddings\":[" + embeddings + "]}";
    }

    private AppProperties properties(String ollamaUrl) {
        return new AppProperties(
                "http://localhost:3000", 3_600_000L, 90, 40, 20, 7, 25, 500,
                new AppProperties.Fetch(
                        Duration.ofSeconds(10), Duration.ofSeconds(10), 2_097_152, 5, true),
                new AppProperties.DeepSeek("http://localhost:9", "key", "deepseek-flash"),
                new AppProperties.Ollama(ollamaUrl, "nomic-embed-text"),
                new AppProperties.Embedding("ollama",
                        new AppProperties.Embedding.OpenAi(
                                "https://api.jina.ai/v1", "test-key", "jina-embeddings-v2-base-en")));
    }
}
