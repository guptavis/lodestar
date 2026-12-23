package com.lodestar.support;

import com.lodestar.ranking.ChatClient;

import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Stream;

public class FakeChatClient implements ChatClient {

    private final Queue<String> responses = new ConcurrentLinkedQueue<>();
    private final Queue<Stream<String>> chunked = new ConcurrentLinkedQueue<>();
    private final List<String> prompts = new CopyOnWriteArrayList<>();

    public void enqueue(String... values) {
        for (String value : values) {
            responses.add(value);
        }
    }

    public void enqueueChunks(String... chunks) {
        chunked.add(Arrays.stream(chunks));
    }

    public void reset() {
        responses.clear();
        chunked.clear();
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

    @Override
    public Stream<String> stream(String systemPrompt, String userPrompt) {
        prompts.add(systemPrompt + "\n\n" + userPrompt);
        Stream<String> stream = chunked.poll();
        if (stream != null) {
            return stream;
        }
        String response = responses.poll();
        return response == null ? Stream.empty() : Stream.of(response);
    }
}
