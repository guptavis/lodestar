package com.lodestar.article;

import com.lodestar.config.AppProperties;
import com.lodestar.profile.EmbeddingClient;
import com.lodestar.profile.EmbeddingException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    private static final int BATCH_SIZE = 32;
    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_TEXT_LENGTH = 8000;

    private final ArticleRepository articles;
    private final EmbeddingClient embeddings;
    private final AppProperties properties;

    public EmbeddingService(
            ArticleRepository articles,
            EmbeddingClient embeddings,
            AppProperties properties) {
        this.articles = articles;
        this.embeddings = embeddings;
        this.properties = properties;
    }

    public int embedFeed(long feedId) {
        int embedded = 0;
        while (true) {
            List<Article> batch = articles.findUnembedded(feedId, BATCH_SIZE);
            if (batch.isEmpty()) {
                return embedded;
            }
            List<String> texts = batch.stream().map(this::embeddingText).toList();
            List<float[]> vectors = embedWithRetry(texts);
            for (int i = 0; i < batch.size(); i++) {
                articles.updateEmbedding(
                        batch.get(i).id(), vectors.get(i), properties.ollama().model());
            }
            embedded += batch.size();
        }
    }

    private String embeddingText(Article article) {
        String body = article.content() != null && !article.content().isBlank()
                ? article.content()
                : article.summary();
        String text = article.title() + "\n\n" + (body == null ? "" : body);
        return text.length() <= MAX_TEXT_LENGTH
                ? text
                : text.substring(0, MAX_TEXT_LENGTH);
    }

    private List<float[]> embedWithRetry(List<String> texts) {
        EmbeddingException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return embeddings.embed(texts);
            } catch (EmbeddingException ex) {
                last = ex;
                log.warn("Embedding attempt {} failed: {}", attempt, ex.getMessage());
                sleep(attempt);
            }
        }
        throw last == null ? new EmbeddingException("Embedding failed") : last;
    }

    private void sleep(int attempt) {
        try {
            Thread.sleep(1000L * (1L << (attempt - 1)));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new EmbeddingException("Embedding retry interrupted", ex);
        }
    }
}
