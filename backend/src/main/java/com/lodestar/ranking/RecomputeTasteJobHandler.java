package com.lodestar.ranking;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class RecomputeTasteJobHandler implements JobHandler {

    private final TasteService tastes;
    private final ObjectMapper objectMapper;

    public RecomputeTasteJobHandler(TasteService tastes, ObjectMapper objectMapper) {
        this.tastes = tastes;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "recompute_taste";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            String value = payload.path("userId").asText();
            if (value.isBlank()) {
                throw new IllegalArgumentException("recompute_taste payload is missing userId");
            }
            tastes.recompute(UUID.fromString(value));
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid recompute_taste payload", ex);
        }
    }
}
