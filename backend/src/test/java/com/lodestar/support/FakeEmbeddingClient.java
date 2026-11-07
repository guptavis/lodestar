package com.lodestar.support;

import com.lodestar.common.VectorUtils;
import com.lodestar.profile.EmbeddingClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class FakeEmbeddingClient implements EmbeddingClient {

    private final List<Integer> batchSizes = new CopyOnWriteArrayList<>();
    private volatile RuntimeException failure;
    private volatile boolean emptyBatch;
    private volatile boolean requireNoTransaction;

    @Override
    public List<float[]> embed(List<String> texts) {
        if (failure != null) {
            throw failure;
        }
        if (requireNoTransaction && TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Embedding must not run inside a transaction");
        }
        batchSizes.add(texts.size());
        if (emptyBatch) {
            return List.of();
        }
        return texts.stream().map(FakeEmbeddingClient::vector).toList();
    }

    public List<Integer> batchSizes() {
        return List.copyOf(batchSizes);
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    public void returnEmptyBatch() {
        this.emptyBatch = true;
    }

    public void requireNoTransaction() {
        this.requireNoTransaction = true;
    }

    public void reset() {
        batchSizes.clear();
        failure = null;
        emptyBatch = false;
        requireNoTransaction = false;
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
