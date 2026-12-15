package com.lodestar.ranking;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class SynthesizeInterestThemesJobHandler implements JobHandler {

    private final InterestThemeService service;
    private final ObjectMapper objectMapper;

    public SynthesizeInterestThemesJobHandler(InterestThemeService service, ObjectMapper objectMapper) {
        this.service = service;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "synthesize_interest_themes";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            String userId = payload.path("userId").asText();
            if (userId.isBlank()) {
                throw new IllegalArgumentException("synthesize_interest_themes payload is missing userId");
            }
            service.synthesize(UUID.fromString(userId));
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid synthesize_interest_themes payload", ex);
        }
    }
}
