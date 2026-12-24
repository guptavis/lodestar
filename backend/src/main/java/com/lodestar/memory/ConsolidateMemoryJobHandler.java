package com.lodestar.memory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ConsolidateMemoryJobHandler implements JobHandler {

    private final MemoryConsolidationService consolidation;
    private final ObjectMapper objectMapper;

    public ConsolidateMemoryJobHandler(
            MemoryConsolidationService consolidation,
            ObjectMapper objectMapper) {
        this.consolidation = consolidation;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return MemoryEventService.CONSOLIDATE_JOB;
    }

    @Override
    public void handle(Job job) {
        String userId;
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            userId = payload.path("userId").asText(null);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid consolidate_memory payload", ex);
        }
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("consolidate_memory payload is missing userId");
        }
        consolidation.consolidate(UUID.fromString(userId));
    }
}
