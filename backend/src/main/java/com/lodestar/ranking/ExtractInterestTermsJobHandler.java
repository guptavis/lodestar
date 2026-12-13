package com.lodestar.ranking;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ExtractInterestTermsJobHandler implements JobHandler {

    private final InterestExtractionService extraction;
    private final ObjectMapper objectMapper;

    public ExtractInterestTermsJobHandler(InterestExtractionService extraction, ObjectMapper objectMapper) {
        this.extraction = extraction;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "extract_interest_terms";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            String userId = payload.path("userId").asText();
            long articleId = payload.path("articleId").asLong();
            String action = payload.path("action").asText();
            if (userId.isBlank() || articleId <= 0 || action.isBlank()) {
                throw new IllegalArgumentException(
                        "extract_interest_terms payload is missing userId, articleId, or action");
            }
            extraction.extract(UUID.fromString(userId), articleId, action);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid extract_interest_terms payload", ex);
        }
    }
}
