package com.lodestar.learning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.VectorUtils;
import com.lodestar.config.AppProperties;
import com.lodestar.jobs.JobRepository;
import com.lodestar.profile.EmbeddingClient;
import com.lodestar.profile.EmbeddingException;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TrackGoalEmbeddingService {

    private static final int EMBEDDING_DIMENSION = 768;
    private static final int MAX_TEXT_LENGTH = 8000;

    private final LearningTrackRepository tracks;
    private final EmbeddingClient embeddings;
    private final UserRepository users;
    private final JobRepository jobs;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public TrackGoalEmbeddingService(
            LearningTrackRepository tracks,
            EmbeddingClient embeddings,
            UserRepository users,
            JobRepository jobs,
            AppProperties properties,
            ObjectMapper objectMapper) {
        this.tracks = tracks;
        this.embeddings = embeddings;
        this.users = users;
        this.jobs = jobs;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public void embed(UUID userId, long trackId) {
        LearningTrack track = tracks.findByIdForUser(userId, trackId).orElse(null);
        if (track == null || track.goal() == null || track.goal().isBlank()) {
            return;
        }
        List<float[]> vectors = embeddings.embed(List.of(embeddingText(track)));
        if (vectors == null || vectors.size() != 1 || vectors.getFirst() == null) {
            throw new EmbeddingException(
                    "Embedding provider returned an unexpected number of vectors");
        }
        if (vectors.getFirst().length != EMBEDDING_DIMENSION) {
            throw new EmbeddingException("Embedding returned vector of dimension "
                    + vectors.getFirst().length + ", expected " + EMBEDDING_DIMENSION);
        }
        float[] normalized = VectorUtils.normalize(vectors.getFirst());
        int updated = tracks.updateGoalEmbedding(
                userId, trackId, track.title(), track.goal(), normalized, embeddingModel());
        if (updated == 0) {
            return;
        }
        users.bumpRankingVersion(userId);
        enqueueScoreIfAbsent(userId);
    }

    private String embeddingText(LearningTrack track) {
        String title = track.title() == null ? "" : track.title();
        String goal = track.goal() == null ? "" : track.goal();
        String text = title + "\n\n" + goal;
        return text.length() <= MAX_TEXT_LENGTH ? text : text.substring(0, MAX_TEXT_LENGTH);
    }

    private String embeddingModel() {
        AppProperties.Embedding embedding = properties.embedding();
        if (embedding != null && "openai".equalsIgnoreCase(embedding.provider())
                && embedding.openai() != null && embedding.openai().model() != null) {
            return embedding.openai().model();
        }
        return properties.ollama().model();
    }

    private void enqueueScoreIfAbsent(UUID userId) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("userId", userId.toString());
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
        if (!jobs.existsActive("score_user_articles", json)) {
            jobs.enqueue("score_user_articles", json);
        }
    }
}
