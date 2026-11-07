package com.lodestar.support;

import com.lodestar.common.VectorUtils;
import com.lodestar.profile.EmbeddingClient;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class FakeEmbeddingClient implements EmbeddingClient {

    private final List<Integer> batchSizes = new CopyOnWriteArrayList<>();

    @Override
    public List<float[]> embed(List<String> texts) {
        batchSizes.add(texts.size());
        return texts.stream().map(FakeEmbeddingClient::vector).toList();
    }

    public List<Integer> batchSizes() {
        return List.copyOf(batchSizes);
    }

    public void reset() {
        batchSizes.clear();
    }

    public static float[] vector(String text) {
        long hash = 1125899906842597L;
        for (int i = 0; i < text.length(); i++) {
            hash = 31 * hash + text.charAt(i);
        }
        float[] vector = new float[768];
        for (int i = 0; i < vector.length; i++) {
            hash = 31 * hash + i;
            vector[i] = ((hash % 2000) / 1000f) - 1f;
        }
        return VectorUtils.normalize(vector);
    }
}
