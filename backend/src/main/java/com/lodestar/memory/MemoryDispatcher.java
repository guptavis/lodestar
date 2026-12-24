package com.lodestar.memory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.JobRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
public class MemoryDispatcher {

    private final MemoryRepository memories;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;

    public MemoryDispatcher(
            MemoryRepository memories,
            JobRepository jobs,
            ObjectMapper objectMapper) {
        this.memories = memories;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
    }

    @Scheduled(cron = "${app.memory-nightly-cron:0 15 3 * * *}")
    public int dispatch() {
        int enqueued = 0;
        for (UUID userId : memories.findDirtyUserIds()) {
            String payload = payload(userId);
            if (!jobs.existsActive(MemoryEventService.CONSOLIDATE_JOB, payload)) {
                jobs.enqueue(MemoryEventService.CONSOLIDATE_JOB, payload);
                enqueued++;
            }
        }
        return enqueued;
    }

    private String payload(UUID userId) {
        try {
            return objectMapper.writeValueAsString(Map.of("userId", userId.toString()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize memory dispatcher payload", ex);
        }
    }
}
