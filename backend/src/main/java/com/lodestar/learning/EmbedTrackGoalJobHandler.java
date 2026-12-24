package com.lodestar.learning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class EmbedTrackGoalJobHandler implements JobHandler {

    private final TrackGoalEmbeddingService service;
    private final ObjectMapper objectMapper;

    public EmbedTrackGoalJobHandler(
            TrackGoalEmbeddingService service,
            ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "embed_track_goal";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            String userId = payload.path("userId").asText();
            long trackId = payload.path("trackId").asLong();
            if (userId.isBlank()) {
                throw new IllegalArgumentException("embed_track_goal payload is missing userId");
            }
            if (trackId <= 0) {
                throw new IllegalArgumentException("embed_track_goal payload is missing trackId");
            }
            service.embed(UUID.fromString(userId), trackId);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid embed_track_goal payload", ex);
        }
    }
}
