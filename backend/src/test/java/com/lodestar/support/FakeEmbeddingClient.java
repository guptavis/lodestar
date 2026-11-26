package com.lodestar.support;

import com.lodestar.common.VectorUtils;
import com.lodestar.profile.EmbeddingClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class FakeEmbeddingClient implements EmbeddingClient {

    private final List<Integer> batchSizes = new CopyOnWriteArrayList<>();
    private final List<String> texts = new CopyOnWriteArrayList<>();
    private volatile RuntimeException failure;
    private volatile RuntimeException nextFailure;
    private volatile boolean emptyBatch;
    private volatile boolean fewerVectors;
    private volatile boolean requireNoTransaction;
    private volatile int vectorDim = 768;

    @Override
    public List<float[]> embed(List<String> input) {
        RuntimeException oneShot = nextFailure;
        if (oneShot != null) {
            nextFailure = null;
            throw oneShot;
        }
        if (failure != null) {
            throw failure;
        }
        if (requireNoTransaction && TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Embedding must not run inside a transaction");
        }
        batchSizes.add(input.size());
        texts.addAll(input);
        if (emptyBatch) {
            return List.of();
        }
        List<float[]> vectors = input.stream()
                .map(text -> vector(text, vectorDim))
                .toList();
        if (fewerVectors && !vectors.isEmpty()) {
            return vectors.subList(0, vectors.size() - 1);
        }
        return vectors;
    }

    public List<Integer> batchSizes() {
        return List.copyOf(batchSizes);
    }

    public List<String> texts() {
        return List.copyOf(texts);
    }

    public void failWith(RuntimeException failure) {
        this.failure = failure;
    }

    public void failOnceWith(RuntimeException failure) {
        this.nextFailure = failure;
    }

    public void returnEmptyBatch() {
        this.emptyBatch = true;
    }

    public void returnFewerVectors() {
        this.fewerVectors = true;
    }

    public void returnWrongSizedVectors(int dim) {
        this.vectorDim = dim;
    }

    public void requireNoTransaction() {
        this.requireNoTransaction = true;
    }

    public void reset() {
        batchSizes.clear();
        texts.clear();
        failure = null;
        nextFailure = null;
        emptyBatch = false;
        fewerVectors = false;
        requireNoTransaction = false;
        vectorDim = 768;
    }

    public static float[] vector(String text) {
        return vector(text, 768);
    }

    private static float[] vector(String text, int dim) {
        long hash = 1125899906842597L;
        for (int i = 0; i < text.length(); i++) {
            hash = 31 * hash + text.charAt(i);
        }
        float[] vector = new float[dim];
        for (int i = 0; i < vector.length; i++) {
            hash = 31 * hash + i;
            vector[i] = ((hash % 2000) / 1000f) - 1f;
        }
        return VectorUtils.normalize(vector);
    }
}
