package com.lodestar.profile;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.ApiException;
import com.lodestar.common.VectorUtils;
import com.lodestar.jobs.JobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ProfileService {

    private final UserRepository users;
    private final EmbeddingClient embeddings;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;

    public ProfileService(
            UserRepository users,
            EmbeddingClient embeddings,
            JobRepository jobs,
            ObjectMapper objectMapper) {
        this.users = users;
        this.embeddings = embeddings;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public User save(UUID userId, String interestProfile) {
        User user = users.findById(userId).orElseThrow(
                () -> new ApiException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
        int nextVersion = user.profileVersion() + 1;
        users.updateProfile(userId, interestProfile, nextVersion);

        List<float[]> vectors = embeddings.embed(List.of(interestProfile));
        float[] profileVector = VectorUtils.normalize(vectors.getFirst());
        users.updateVectors(userId, profileVector, profileVector);

        jobs.enqueue("score_user_articles", payload(Map.of("userId", userId.toString())));
        return users.findById(userId).orElseThrow();
    }

    private String payload(Map<String, String> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }
}
