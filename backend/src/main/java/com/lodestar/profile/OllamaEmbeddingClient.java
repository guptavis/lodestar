package com.lodestar.profile;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.lodestar.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "app.embedding.provider", havingValue = "ollama", matchIfMissing = true)
public class OllamaEmbeddingClient implements EmbeddingClient {

    private static final int DIMENSIONS = 768;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(300);

    private final RestClient http;
    private final AppProperties.Ollama config;

    @Autowired
    public OllamaEmbeddingClient(RestClient.Builder builder, AppProperties properties) {
        this(builder, properties, CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    OllamaEmbeddingClient(
            RestClient.Builder builder,
            AppProperties properties,
            Duration connectTimeout,
            Duration readTimeout) {
        this.config = properties.ollama();
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build();
        JdkClientHttpRequestFactory requestFactory =
                new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        this.http = builder
                .baseUrl(config.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        if (texts.isEmpty()) {
            return List.of();
        }
        EmbeddingResponse response;
        try {
            response = http.post()
                    .uri("/api/embed")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", config.model(), "input", texts))
                    .retrieve()
                    .body(EmbeddingResponse.class);
        } catch (RestClientResponseException ex) {
            throw new EmbeddingException("Ollama embedding request failed: " + ex.getStatusCode(), ex);
        } catch (RestClientException ex) {
            throw new EmbeddingException("Ollama embedding request failed", ex);
        }
        if (response == null || response.embeddings() == null
                || response.embeddings().size() != texts.size()) {
            throw new EmbeddingException("Ollama returned an unexpected number of embeddings");
        }
        for (float[] embedding : response.embeddings()) {
            if (embedding == null || embedding.length != DIMENSIONS) {
                throw new EmbeddingException("Expected " + DIMENSIONS + " dimensions but got "
                        + (embedding == null ? "null" : embedding.length));
            }
        }
        return response.embeddings();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EmbeddingResponse(List<float[]> embeddings) {
    }
}
