package com.lodestar.ranking;

public interface ChatClient {

    String complete(String systemPrompt, String userPrompt);
}
