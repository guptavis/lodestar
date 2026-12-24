package com.lodestar.learning;

import java.time.Instant;

public record LearningTrackItem(
        long id,
        long trackId,
        Long articleId,
        String title,
        String link,
        String source,
        Instant completedAt,
        Instant createdAt
) {
}
