package com.lodestar.ranking;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ScoreUserJobHandler implements JobHandler {

    private final RankingService ranking;
    private final ObjectMapper objectMapper;

    public ScoreUserJobHandler(RankingService ranking, ObjectMapper objectMapper) {
        this.ranking = ranking;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "score_user_articles";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            String value = payload.path("userId").asText();
            if (value.isBlank()) {
                throw new IllegalArgumentException("score_user_articles payload is missing userId");
            }
            ranking.rankForUser(UUID.fromString(value));
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid score_user_articles payload", ex);
        }
    }
}
