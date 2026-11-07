package com.lodestar.profile;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.lodestar.config.AppProperties;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;

@Component
public class OllamaEmbeddingClient implements EmbeddingClient {

    private static final int DIMENSIONS = 768;

    private final RestClient http;
    private final AppProperties.Ollama config;

    public OllamaEmbeddingClient(RestClient.Builder builder, AppProperties properties) {
        this.config = properties.ollama();
        this.http = builder.baseUrl(config.baseUrl()).build();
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
        } catch (RestClientException ex) {
            throw new EmbeddingException("Ollama embedding request failed", ex);
        }
        if (response == null || response.embeddings() == null
                || response.embeddings().size() != texts.size()) {
            throw new EmbeddingException("Ollama returned an unexpected number of embeddings");
        }
        for (float[] embedding : response.embeddings()) {
            if (embedding.length != DIMENSIONS) {
                throw new EmbeddingException(
                        "Expected " + DIMENSIONS + " dimensions but got " + embedding.length);
            }
        }
        return response.embeddings();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EmbeddingResponse(List<float[]> embeddings) {
    }
}
