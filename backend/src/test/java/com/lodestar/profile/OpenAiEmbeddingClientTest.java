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

class OpenAiEmbeddingClientTest {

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
    void sendsABatchWithBearerAuthAndParses768DimensionalVectors() {
        stubFor(post(urlEqualTo("/embeddings"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(embeddingsJson(2, 768))));

        OpenAiEmbeddingClient client = new OpenAiEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        List<float[]> result = client.embed(List.of("first", "second"));

        assertThat(result).hasSize(2);
        assertThat(result.getFirst()).hasSize(768);
        verify(postRequestedFor(urlEqualTo("/embeddings"))
                .withHeader("Authorization", equalTo("Bearer test-key"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("jina-embeddings-v2-base-en")))
                .withRequestBody(matchingJsonPath("$.input[0]", equalTo("first")))
                .withRequestBody(matchingJsonPath("$.input[1]", equalTo("second"))));
    }

    @Test
    void rejectsWrongVectorDimensions() {
        stubFor(post(urlEqualTo("/embeddings"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody(embeddingsJson(1, 3))));

        OpenAiEmbeddingClient client = new OpenAiEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        assertThatThrownBy(() -> client.embed(List.of("text")))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("768");
    }

    @Test
    void rejectsNullEmbeddingEntries() {
        stubFor(post(urlEqualTo("/embeddings"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"data\":[{\"index\":0,\"embedding\":null}]}")));

        OpenAiEmbeddingClient client = new OpenAiEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        assertThatThrownBy(() -> client.embed(List.of("text")))
                .isInstanceOf(EmbeddingException.class)
                .hasMessageContaining("768");
    }

    @Test
    void wrapsProviderFailures() {
        stubFor(post(urlEqualTo("/embeddings"))
                .willReturn(aResponse().withStatus(401)));

        OpenAiEmbeddingClient client = new OpenAiEmbeddingClient(
                RestClient.builder(), properties(server.baseUrl()));

        assertThatThrownBy(() -> client.embed(List.of("text")))
                .isInstanceOf(EmbeddingException.class);
    }

    private String embeddingsJson(int count, int dimensions) {
        String vector = String.join(",", Collections.nCopies(dimensions, "0.5"));
        StringBuilder data = new StringBuilder("[");
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                data.append(',');
            }
            data.append("{\"index\":").append(i)
                    .append(",\"embedding\":[").append(vector).append("]}");
        }
        data.append(']');
        return "{\"data\":" + data + "}";
    }

    private AppProperties properties(String baseUrl) {
        return new AppProperties(
                "http://localhost:3000", 3_600_000L, 90, 40, 20, 7, 25, 500,
                new AppProperties.Fetch(
                        Duration.ofSeconds(10), Duration.ofSeconds(10), 2_097_152, 5, true),
                new AppProperties.DeepSeek("http://localhost:9", "key", "deepseek-flash"),
                new AppProperties.Ollama("http://localhost:11434", "nomic-embed-text"),
                new AppProperties.Embedding("openai",
                        new AppProperties.Embedding.OpenAi(
                                baseUrl, "test-key", "jina-embeddings-v2-base-en")));
    }
}
