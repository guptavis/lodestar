package com.lodestar.ranking;

import java.util.stream.Stream;

public interface ChatClient {

    String complete(String systemPrompt, String userPrompt);

    default Stream<String> stream(String systemPrompt, String userPrompt) {
        return Stream.of(complete(systemPrompt, userPrompt));
    }
}
