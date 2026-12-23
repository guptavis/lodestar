package com.lodestar.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.config.AppProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

class DeepSeekChatClientTest {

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
    void sendsOpenAiCompatibleJsonWithThinkingDisabled() {
        stubFor(post(urlEqualTo("/chat/completions")).willReturn(aResponse()
                .withHeader("Content-Type", "application/json")
                .withBody("""
                        {"choices":[{"message":{"content":"[{\\"article_id\\":1}]"}}],
                         "usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}
                        """)));

        DeepSeekChatClient client = client();

        String response = client.complete("system prompt", "user prompt");

        assertThat(response).isEqualTo("[{\"article_id\":1}]");
        verify(postRequestedFor(urlEqualTo("/chat/completions"))
                .withHeader("Authorization", equalTo("Bearer test-key"))
                .withRequestBody(matchingJsonPath("$.model", equalTo("deepseek-flash")))
                .withRequestBody(matchingJsonPath("$.temperature", equalTo("0.2")))
                .withRequestBody(matchingJsonPath("$.messages[0].role", equalTo("system")))
                .withRequestBody(matchingJsonPath("$.messages[0].content", equalTo("system prompt")))
                .withRequestBody(matchingJsonPath("$.messages[1].role", equalTo("user")))
                .withRequestBody(matchingJsonPath("$.response_format.type", equalTo("json_object")))
                .withRequestBody(matchingJsonPath("$.thinking.type", equalTo("disabled"))));
    }

    @Test
    void wrapsProviderFailures() {
        stubFor(post(urlEqualTo("/chat/completions"))
                .willReturn(aResponse().withStatus(500)));

        assertThatThrownBy(() -> client().complete("system", "user"))
                .isInstanceOf(ChatException.class);
    }

    @Test
    void streamsDeltasFromServerSentEvents() {
        stubFor(post(urlEqualTo("/chat/completions")).willReturn(aResponse()
                .withHeader("Content-Type", "text/event-stream")
                .withBody("data: {\"choices\":[{\"delta\":{\"content\":\"Hello\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\" world\"}}]}\n\n" +
                        "data: [DONE]\n\n")));

        Stream<String> chunks = client().stream("system prompt", "user prompt");

        assertThat(chunks.collect(Collectors.joining())).isEqualTo("Hello world");
        verify(postRequestedFor(urlEqualTo("/chat/completions"))
                .withRequestBody(matchingJsonPath("$.stream", equalTo("true")))
                .withRequestBody(matchingJsonPath("$.messages[1].content", equalTo("user prompt"))));
    }

    private DeepSeekChatClient client() {
        AppProperties properties = new AppProperties(
                "http://localhost:3000", 3_600_000L, 90, 40, 20, 7, 25, 500,
                new AppProperties.Fetch(
                        Duration.ofSeconds(10), Duration.ofSeconds(10), 2_097_152, 5, true),
                new AppProperties.DeepSeek(server.baseUrl(), "test-key", "deepseek-flash"),
                new AppProperties.Ollama("http://localhost:11434", "nomic-embed-text"),
                new AppProperties.Embedding("ollama",
                        new AppProperties.Embedding.OpenAi(
                                "https://api.jina.ai/v1", "test-key", "jina-embeddings-v2-base-en")));
        RestClient http = RestClient.builder().baseUrl(server.baseUrl()).build();
        return new DeepSeekChatClient(http, new ObjectMapper(), properties);
    }
}
