package com.lodestar.dev;

import com.lodestar.common.VectorUtils;
import com.lodestar.profile.EmbeddingClient;

import java.util.List;

public class HashEmbeddingClient implements EmbeddingClient {

    @Override
    public List<float[]> embed(List<String> texts) {
        return texts.stream().map(HashEmbeddingClient::vector).toList();
    }

    static float[] vector(String text) {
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
