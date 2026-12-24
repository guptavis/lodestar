package com.lodestar.memory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.JobRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
public class MemoryEventService {

    public static final String CONSOLIDATE_JOB = "consolidate_memory";
    static final Duration DEBOUNCE = Duration.ofMinutes(15);
    static final Duration MAX_DEFER = Duration.ofHours(2);

    private final MemoryRepository memories;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public MemoryEventService(
            MemoryRepository memories,
            JobRepository jobs,
            ObjectMapper objectMapper,
            Clock clock) {
        this.memories = memories;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public void recordEvent(UUID userId, MemorySource source) {
        MemorySettings settings = memories.findSettings(userId);
        if (!settings.enabled() || !settings.allows(source)) {
            return;
        }
        markDirtyAndSchedule(userId);
    }

    public void recordWeeklyReflection(UUID userId) {
        MemorySettings settings = memories.findSettings(userId);
        if (!settings.enabled() || !settings.weeklyReflection()) {
            return;
        }
        markDirtyAndSchedule(userId);
    }

    public void settingsChanged(UUID userId) {
        if (!memories.findSettings(userId).enabled()) {
            return;
        }
        markDirtyAndSchedule(userId);
    }

    public void markDirtyAndSchedule(UUID userId) {
        Instant now = clock.instant();
        Instant first = memories.markDirty(userId);
        Instant due = now.plus(DEBOUNCE);
        Instant cap = first.plus(MAX_DEFER);
        if (due.isAfter(cap)) {
            due = cap;
        }
        String payload = payload(userId);
        if (jobs.reschedulePending(CONSOLIDATE_JOB, payload, due) == 0) {
            jobs.enqueueAt(CONSOLIDATE_JOB, payload, due);
        }
    }

    public String payload(UUID userId) {
        try {
            return objectMapper.writeValueAsString(Map.of("userId", userId.toString()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize memory job payload", ex);
        }
    }
}
