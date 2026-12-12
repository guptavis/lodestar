package com.lodestar.dev;

import com.lodestar.profile.EmbeddingClient;
import com.lodestar.ranking.ChatClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("dev & !test")
public class DevAiConfig {

    @Bean
    @Primary
    @ConditionalOnProperty(name = "app.ai.fake-embedding", havingValue = "true", matchIfMissing = true)
    EmbeddingClient devEmbeddingClient() {
        return new HashEmbeddingClient();
    }

    @Bean
    @Primary
    @ConditionalOnProperty(name = "app.ai.fake-chat", havingValue = "true", matchIfMissing = true)
    ChatClient devChatClient() {
        return new StubChatClient();
    }
}
