package com.lodestar.article;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

@Component
public class EmbedArticlesJobHandler implements JobHandler {

    private final EmbeddingService embeddings;
    private final ObjectMapper objectMapper;

    public EmbedArticlesJobHandler(EmbeddingService embeddings, ObjectMapper objectMapper) {
        this.embeddings = embeddings;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "embed_articles";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            long feedId = payload.path("feedId").asLong(0);
            if (feedId <= 0) {
                throw new IllegalArgumentException("embed_articles payload is missing feedId");
            }
            embeddings.embedFeed(feedId);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid embed_articles payload", ex);
        }
    }
}
