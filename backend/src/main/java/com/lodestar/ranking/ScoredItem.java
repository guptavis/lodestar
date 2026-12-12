package com.lodestar.ranking;

import java.time.Instant;

public record ScoredItem(
        long articleId,
        long feedId,
        String title,
        String link,
        String source,
        Instant publishedAt,
        int relevance,
        String summary,
        String reason,
        String feedback
) {
}
