package com.lodestar.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String baseUrl,
        long pollIntervalMs,
        int retentionDays,
        int scoreThreshold,
        int candidateLimit,
        int candidateWindowDays,
        int hourlyScoreLimit,
        int dailyScoreLimit,
        Fetch fetch,
        DeepSeek deepseek,
        Ollama ollama,
        Embedding embedding
) {
    public record Fetch(
            Duration connectTimeout,
            Duration readTimeout,
            int maxBytes,
            int maxRedirects,
            boolean allowPrivateAddresses
    ) {}

    public record DeepSeek(String baseUrl, String apiKey, String model) {}

    public record Ollama(String baseUrl, String model) {}

    public record Embedding(String provider, OpenAi openai) {
        public record OpenAi(String baseUrl, String apiKey, String model) {}
    }
}
