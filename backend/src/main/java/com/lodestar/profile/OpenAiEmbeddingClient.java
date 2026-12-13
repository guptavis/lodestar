package com.lodestar.profile;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.lodestar.config.AppProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Embeddings via any OpenAI-compatible /embeddings endpoint (OpenAI, Jina AI,
 * Gemini's OpenAI-compat layer, etc.). Configured through {@code app.embedding.openai.*}.
 */
@Component
@ConditionalOnProperty(name = "app.embedding.provider", havingValue = "openai")
public class OpenAiEmbeddingClient implements EmbeddingClient {

    private static final int DIMENSIONS = 768;
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(60);

    private final RestClient http;
    private final AppProperties.Embedding.OpenAi config;

    @Autowired
    public OpenAiEmbeddingClient(RestClient.Builder builder, AppProperties properties) {
        this(builder, properties, CONNECT_TIMEOUT, READ_TIMEOUT);
    }

    OpenAiEmbeddingClient(
            RestClient.Builder builder,
            AppProperties properties,
            Duration connectTimeout,
            Duration readTimeout) {
        this.config = properties.embedding().openai();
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
                    .uri("/embeddings")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + config.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model", config.model(), "input", texts))
                    .retrieve()
                    .body(EmbeddingResponse.class);
        } catch (RestClientResponseException ex) {
            throw new EmbeddingException("Cloud embedding request failed: " + ex.getStatusCode(), ex);
        } catch (RestClientException ex) {
            throw new EmbeddingException("Cloud embedding request failed", ex);
        }
        if (response == null || response.data() == null
                || response.data().size() != texts.size()) {
            throw new EmbeddingException(
                    "Cloud embedding provider returned an unexpected number of embeddings");
        }
        List<float[]> embeddings = response.data().stream()
                .sorted(Comparator.comparingInt(EmbeddingResponse.Data::index))
                .map(EmbeddingResponse.Data::embedding)
                .toList();
        for (float[] embedding : embeddings) {
            if (embedding == null || embedding.length != DIMENSIONS) {
                throw new EmbeddingException("Expected " + DIMENSIONS + " dimensions but got "
                        + (embedding == null ? "null" : embedding.length));
            }
        }
        return embeddings;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record EmbeddingResponse(List<Data> data) {
        @JsonIgnoreProperties(ignoreUnknown = true)
        public record Data(int index, float[] embedding) {
        }
    }
}
