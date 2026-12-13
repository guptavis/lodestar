package com.lodestar.ranking;

import com.lodestar.article.ArticleRepository;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.VectorUtils;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
public class TasteService {

    private final UserRepository users;
    private final ArticleRepository articles;

    public TasteService(UserRepository users, ArticleRepository articles) {
        this.users = users;
        this.articles = articles;
    }

    public void recompute(UUID userId) {
        float[] profile = users.findProfileEmbedding(userId).orElse(null);
        if (profile == null) {
            return;
        }
        List<float[]> liked = articles.findEmbeddingsForFeedback(userId, "like");
        List<float[]> disliked = articles.findEmbeddingsForFeedback(userId, "dislike");
        float[] taste;
        if (liked.isEmpty() && disliked.isEmpty()) {
            taste = VectorUtils.normalize(profile);
        } else {
            float[] zero = new float[profile.length];
            float[] likedMean = liked.isEmpty() ? zero : VectorUtils.mean(liked);
            float[] dislikedMean = disliked.isEmpty() ? zero : VectorUtils.mean(disliked);
            float[] affinity = VectorUtils.subtract(likedMean, dislikedMean);
            taste = VectorUtils.blend(
                    VectorUtils.normalize(profile), 0.7,
                    VectorUtils.normalize(affinity), 0.3);
        }
        users.updateTasteVector(userId, taste);
    }
}
