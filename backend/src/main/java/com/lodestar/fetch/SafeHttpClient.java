package com.lodestar.fetch;

import com.lodestar.config.AppProperties;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

@Component
public class SafeHttpClient {

    private final SsrfGuard guard;
    private final AppProperties properties;
    private final HttpClient http;

    public SafeHttpClient(SsrfGuard guard, AppProperties properties) {
        this.guard = guard;
        this.properties = properties;
        this.http = HttpClient.newBuilder()
                .connectTimeout(properties.fetch().connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public HttpResult get(String url, Map<String, String> headers) {
        String current = url;
        int redirects = 0;
        while (true) {
            guard.check(current);
            HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(current))
                    .timeout(properties.fetch().readTimeout())
                    .header("User-Agent", "Lodestar/1.0")
                    .GET();
            headers.forEach((name, value) -> request.header(name, value));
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
                    try {
                        current = URI.create(current).resolve(location).toString();
                    } catch (IllegalArgumentException ex) {
                        throw new FetchException("Invalid redirect location from " + current, ex);
                    }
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

    private byte[] readCapped(InputStream input, int maxBytes) {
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
            throw new FetchException("Could not read response body", ex);
        }
    }
}
