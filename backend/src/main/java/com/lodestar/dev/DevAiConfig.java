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
@ConditionalOnProperty(name = "app.ai.fake", havingValue = "true")
public class DevAiConfig {

    @Bean
    @Primary
    EmbeddingClient devEmbeddingClient() {
        return new HashEmbeddingClient();
    }

    @Bean
    @Primary
    ChatClient devChatClient() {
        return new StubChatClient();
    }
}
