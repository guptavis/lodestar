package com.lodestar.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class RestClientConfig {

    @Bean
    RestClient deepSeekRestClient(RestClient.Builder builder, AppProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) properties.fetch().connectTimeout().toMillis());
        factory.setReadTimeout(60_000);
        return builder.baseUrl(properties.deepseek().baseUrl())
                .requestFactory(factory)
                .build();
    }
}
