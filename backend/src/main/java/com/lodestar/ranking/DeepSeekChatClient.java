package com.lodestar.ranking;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

@Component
public class DeepSeekChatClient implements ChatClient {

    private static final Logger log = LoggerFactory.getLogger(DeepSeekChatClient.class);

    private final RestClient http;
    private final AppProperties.DeepSeek config;
    private final ObjectMapper objectMapper;
    private final HttpClient streamingHttp;

    public DeepSeekChatClient(RestClient deepSeekRestClient, ObjectMapper objectMapper,
                              AppProperties properties) {
        this.http = deepSeekRestClient;
        this.objectMapper = objectMapper;
        this.config = properties.deepseek();
        this.streamingHttp = HttpClient.newBuilder().build();
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        Map<String, Object> body = buildBody(systemPrompt, userPrompt, false);
        long started = System.nanoTime();
        ChatResponse response;
        try {
            response = http.post()
                    .uri("/chat/completions")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + config.apiKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(ChatResponse.class);
        } catch (RestClientException ex) {
            throw new ChatException("DeepSeek chat request failed", ex);
        }
        long durationMs = (System.nanoTime() - started) / 1_000_000;
        Usage usage = response == null ? null : response.usage();
        log.info("deepseek.complete duration_ms={} prompt_tokens={} completion_tokens={} total_tokens={}",
                durationMs,
                usage == null ? null : usage.promptTokens(),
                usage == null ? null : usage.completionTokens(),
                usage == null ? null : usage.totalTokens());
        if (response == null || response.choices() == null || response.choices().isEmpty()
                || response.choices().getFirst().message() == null
                || response.choices().getFirst().message().content() == null
                || response.choices().getFirst().message().content().isBlank()) {
            throw new ChatException("DeepSeek returned an empty response");
        }
        return response.choices().getFirst().message().content();
    }

    @Override
    public Stream<String> stream(String systemPrompt, String userPrompt) {
        String json = json(buildBody(systemPrompt, userPrompt, true));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.baseUrl() + "/chat/completions"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + config.apiKey())
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .timeout(Duration.ofSeconds(60))
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        HttpResponse<Stream<String>> response;
        try {
            response = streamingHttp.send(request, HttpResponse.BodyHandlers.ofLines());
        } catch (IOException ex) {
            throw new ChatException("DeepSeek chat request failed", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ChatException("DeepSeek chat request interrupted", ex);
        }
        if (response.statusCode() != 200) {
            throw new ChatException("DeepSeek chat request failed with status " + response.statusCode());
        }
        return response.body()
                .map(DeepSeekChatClient::deltaContent)
                .filter(Objects::nonNull);
    }

    private static String deltaContent(String line) {
        if (line == null || !line.startsWith("data:")) {
            return null;
        }
        String payload = line.substring(5).trim();
        if (payload.isEmpty() || "[DONE]".equals(payload)) {
            return null;
        }
        try {
            JsonNode node = new ObjectMapper().readTree(payload);
            String text = node.path("choices").path(0).path("delta").path("content").asText("");
            return text.isEmpty() ? null : text;
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private Map<String, Object> buildBody(String systemPrompt, String userPrompt, boolean stream) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.model());
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)));
        body.put("temperature", 0.2);
        if (!stream) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        body.put("thinking", Map.of("type", "disabled"));
        body.put("stream", stream);
        return body;
    }

    private String json(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (JsonProcessingException ex) {
            throw new ChatException("Could not serialize request", ex);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ChatResponse(List<Choice> choices, Usage usage) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Choice(Message message) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Message(String content) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Usage(
            @JsonProperty("prompt_tokens") Integer promptTokens,
            @JsonProperty("completion_tokens") Integer completionTokens,
            @JsonProperty("total_tokens") Integer totalTokens) {
    }
}
