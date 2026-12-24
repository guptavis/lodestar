package com.lodestar.ranking;

import com.lodestar.article.ArticleRepository;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.VectorUtils;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class TasteService {

    private static final double FEEDBACK_HALF_LIFE_DAYS = 14.0;
    private static final double PROFILE_WEIGHT = 0.7;
    private static final double AFFINITY_WEIGHT = 0.3;

    private final UserRepository users;
    private final ArticleRepository articles;
    private final Clock clock;

    public TasteService(UserRepository users, ArticleRepository articles, Clock clock) {
        this.users = users;
        this.articles = articles;
        this.clock = clock;
    }

    public void recompute(UUID userId) {
        float[] profile = users.findProfileEmbedding(userId).orElse(null);
        if (profile == null) {
            return;
        }
        Instant now = clock.instant();
        List<ArticleRepository.FeedbackEmbedding> liked =
                articles.findFeedbackEmbeddings(userId, "like");
        List<ArticleRepository.FeedbackEmbedding> disliked =
                articles.findFeedbackEmbeddings(userId, "dislike");
        float[] taste;
        if (liked.isEmpty() && disliked.isEmpty()) {
            taste = VectorUtils.normalize(profile);
        } else {
            float[] zero = new float[profile.length];
            float[] likedMean = weightedMean(liked, now, profile.length);
            float[] dislikedMean = weightedMean(disliked, now, profile.length);
            float[] affinity = VectorUtils.subtract(
                    likedMean == null ? zero : likedMean,
                    dislikedMean == null ? zero : dislikedMean);
            taste = VectorUtils.blend(
                    VectorUtils.normalize(profile), PROFILE_WEIGHT,
                    VectorUtils.normalize(affinity), AFFINITY_WEIGHT);
        }
        users.updateTasteVector(userId, taste);
    }

    private float[] weightedMean(
            List<ArticleRepository.FeedbackEmbedding> items,
            Instant now,
            int dimension) {
        if (items.isEmpty()) {
            return null;
        }
        float[] sum = new float[dimension];
        double totalWeight = 0.0;
        for (ArticleRepository.FeedbackEmbedding item : items) {
            double ageDays = Math.max(0.0,
                    Duration.between(item.updatedAt(), now).toSeconds() / 86400.0);
            double weight = Math.pow(0.5, ageDays / FEEDBACK_HALF_LIFE_DAYS);
            totalWeight += weight;
            for (int i = 0; i < Math.min(dimension, item.embedding().length); i++) {
                sum[i] += item.embedding()[i] * weight;
            }
        }
        if (totalWeight == 0.0) {
            return null;
        }
        for (int i = 0; i < dimension; i++) {
            sum[i] /= (float) totalWeight;
        }
        return sum;
    }
}
