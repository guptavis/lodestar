package com.lodestar.support;

import com.lodestar.ranking.ChatClient;

import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

public class FakeChatClient implements ChatClient {

    private final Queue<String> responses = new ConcurrentLinkedQueue<>();
    private final List<String> prompts = new CopyOnWriteArrayList<>();

    public void enqueue(String... values) {
        for (String value : values) {
            responses.add(value);
        }
    }

    public void reset() {
        responses.clear();
        prompts.clear();
    }

    public List<String> prompts() {
        return List.copyOf(prompts);
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        prompts.add(systemPrompt + "\n\n" + userPrompt);
        String response = responses.poll();
        return response == null ? "{\"scores\":[]}" : response;
    }
}
