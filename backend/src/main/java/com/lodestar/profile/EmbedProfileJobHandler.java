package com.lodestar.profile;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class EmbedProfileJobHandler implements JobHandler {

    private final ProfileService profiles;
    private final ObjectMapper objectMapper;

    public EmbedProfileJobHandler(ProfileService profiles, ObjectMapper objectMapper) {
        this.profiles = profiles;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "embed_profile";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            String value = payload.path("userId").asText();
            if (value.isBlank()) {
                throw new IllegalArgumentException("embed_profile payload is missing userId");
            }
            profiles.embedProfile(UUID.fromString(value));
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid embed_profile payload", ex);
        }
    }
}
