package com.lodestar.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class FakeEmbeddingConfig {

    @Bean
    @Primary
    public FakeEmbeddingClient fakeEmbeddingClient() {
        return new FakeEmbeddingClient();
    }
}
