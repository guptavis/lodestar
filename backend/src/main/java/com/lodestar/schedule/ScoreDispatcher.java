package com.lodestar.schedule;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.config.AppProperties;
import com.lodestar.jobs.JobRepository;
import com.lodestar.ranking.CandidateRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;

@Component
public class ScoreDispatcher {

    private final CandidateRepository candidates;
    private final JobRepository jobs;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public ScoreDispatcher(
            CandidateRepository candidates,
            JobRepository jobs,
            AppProperties properties,
            ObjectMapper objectMapper) {
        this.candidates = candidates;
        this.jobs = jobs;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Scheduled(
            fixedDelayString = "${app.score-dispatch-interval-ms:600000}",
            initialDelayString = "${app.score-dispatch-initial-delay-ms:30000}")
    public int dispatch() {
        int enqueued = 0;
        for (UUID userId : candidates.usersWithCandidates(properties.candidateWindowDays())) {
            String payload = payload(userId);
            if (!jobs.existsPending("score_user_articles", payload)) {
                jobs.enqueue("score_user_articles", payload);
                enqueued++;
            }
        }
        return enqueued;
    }

    private String payload(UUID userId) {
        try {
            return objectMapper.writeValueAsString(Map.of("userId", userId.toString()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }
}
