package com.lodestar.fetch;

import com.lodestar.config.AppProperties;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class SafeHttpClient {

    private static final Set<String> SENSITIVE_HEADERS =
            Set.of("authorization", "cookie", "proxy-authorization");

    private final SsrfGuard guard;
    private final AppProperties properties;
    private final HttpClient http;
    private final ScheduledExecutorService readTimeoutScheduler;

    public SafeHttpClient(SsrfGuard guard, AppProperties properties) {
        this.guard = guard;
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(properties.fetch().connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.readTimeoutScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "safe-http-read-timeout");
            thread.setDaemon(true);
            return thread;
        });
    }

    @PreDestroy
    void shutdown() {
        readTimeoutScheduler.shutdownNow();
    }

    public HttpResult get(String url, Map<String, String> headers) {
        String current = url;
        Map<String, String> currentHeaders = new LinkedHashMap<>(headers);
        int redirects = 0;
        while (true) {
            guard.check(current);
            URI currentUri = URI.create(current);
            HttpRequest.Builder request = HttpRequest.newBuilder(currentUri)
                    .timeout(properties.fetch().readTimeout())
                    .header("User-Agent", "Lodestar/1.0")
                    .GET();
            currentHeaders.forEach((name, value) -> request.header(name, value));
            HttpResponse<InputStream> response;
            try {
                response = http.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new FetchException("Request interrupted for " + current, ex);
            } catch (IOException ex) {
                throw new FetchException("Request failed for " + current, ex);
            }

            int status = response.statusCode();
            if (isRedirect(status)) {
                try {
                    if (redirects >= properties.fetch().maxRedirects()) {
                        throw new FetchException("Too many redirects for " + url);
                    }
                    String redirectSource = current;
                    String location = response.headers().firstValue("Location")
                            .orElseThrow(() -> new FetchException("Redirect without Location from " + redirectSource));
                    URI nextUri;
                    try {
                        nextUri = currentUri.resolve(location);
                    } catch (IllegalArgumentException ex) {
                        throw new FetchException("Invalid redirect location from " + current, ex);
                    }
                    if (!sameOrigin(currentUri, nextUri)) {
                        stripSensitiveHeaders(currentHeaders);
                    }
                    current = nextUri.toString();
                    redirects++;
                    continue;
                } finally {
                    try {
                        response.body().close();
                    } catch (IOException ignored) {
                    }
                }
            }

            byte[] body = readCapped(response.body(), properties.fetch().maxBytes());
            return new HttpResult(
                    status,
                    body,
                    response.headers().firstValue("Content-Type").orElse(""),
                    current,
                    response.headers().firstValue("ETag").orElse(null),
                    response.headers().firstValue("Last-Modified").orElse(null));
        }
    }

    private boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private boolean sameOrigin(URI first, URI second) {
        return scheme(first).equalsIgnoreCase(scheme(second))
                && host(first).equalsIgnoreCase(host(second))
                && effectivePort(first) == effectivePort(second);
    }

    private String scheme(URI uri) {
        return uri.getScheme() == null ? "" : uri.getScheme();
    }

    private String host(URI uri) {
        return uri.getHost() == null ? "" : uri.getHost();
    }

    private int effectivePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private void stripSensitiveHeaders(Map<String, String> headers) {
        headers.keySet().removeIf(name -> SENSITIVE_HEADERS.contains(name.toLowerCase(Locale.ROOT)));
    }

    private byte[] readCapped(InputStream input, int maxBytes) {
        AtomicBoolean timedOut = new AtomicBoolean(false);
        ScheduledFuture<?> deadline = readTimeoutScheduler.schedule(() -> {
            timedOut.set(true);
            try {
                input.close();
            } catch (IOException ignored) {
            }
        }, properties.fetch().readTimeout().toMillis(), TimeUnit.MILLISECONDS);
        try (InputStream stream = input) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            long total = 0;
            int read;
            while ((read = stream.read(buffer)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new FetchException("Response exceeds maximum size of " + maxBytes + " bytes");
                }
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (IOException ex) {
            if (timedOut.get()) {
                throw new FetchException("Response body read timed out", ex);
            }
            throw new FetchException("Could not read response body", ex);
        } finally {
            deadline.cancel(false);
        }
    }
}
