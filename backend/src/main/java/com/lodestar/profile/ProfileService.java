package com.lodestar.profile;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.ApiException;
import com.lodestar.common.VectorUtils;
import com.lodestar.jobs.JobRepository;
import com.lodestar.ranking.InterestThemeRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ProfileService {

    private final UserRepository users;
    private final EmbeddingClient embeddings;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactions;
    private final InterestThemeRepository themes;

    public ProfileService(
            UserRepository users,
            EmbeddingClient embeddings,
            JobRepository jobs,
            ObjectMapper objectMapper,
            TransactionTemplate transactions,
            InterestThemeRepository themes) {
        this.users = users;
        this.embeddings = embeddings;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
        this.transactions = transactions;
        this.themes = themes;
    }

    public User save(UUID userId, String interestProfile) {
        users.findById(userId).orElseThrow(
                () -> new ApiException(HttpStatus.UNAUTHORIZED, "User no longer exists"));

        return transactions.execute(status -> {
            users.updateProfile(userId, interestProfile).orElseThrow(
                    () -> new ApiException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
            jobs.enqueue("embed_profile", payload(Map.of("userId", userId.toString())));
            jobs.enqueue("recompute_taste", payload(Map.of("userId", userId.toString())));
            jobs.enqueue("score_user_articles", payload(Map.of("userId", userId.toString())));
            return users.findById(userId).orElseThrow();
        });
    }

    public void clearLearnedThemes(UUID userId) {
        themes.delete(userId);
        users.bumpRankingVersion(userId);
        jobs.enqueue("score_user_articles", payload(Map.of("userId", userId.toString())));
    }

    public void embedProfile(UUID userId) {
        User user = users.findById(userId).orElse(null);
        if (user == null || !user.onboarded()) {
            return;
        }
        List<float[]> vectors = embeddings.embed(List.of(user.interestProfile()));
        if (vectors == null || vectors.size() != 1 || vectors.getFirst() == null) {
            throw new EmbeddingException(
                    "Embedding provider returned an unexpected number of vectors");
        }
        float[] profileVector = VectorUtils.normalize(vectors.getFirst());
        users.updateVectors(userId, profileVector, profileVector);
        enqueueScoreIfAbsent(userId);
    }

    private void enqueueScoreIfAbsent(UUID userId) {
        String payload = payload(Map.of("userId", userId.toString()));
        if (!jobs.existsActive("score_user_articles", payload)) {
            jobs.enqueue("score_user_articles", payload);
        }
    }

    private String payload(Map<String, String> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }
}
