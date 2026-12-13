package com.lodestar.article;

import java.time.Instant;

public record Article(
        long id,
        long feedId,
        String guid,
        String title,
        String link,
        String summary,
        String content,
        String fullContent,
        Instant fullContentFetchedAt,
        Instant publishedAt,
        Instant fetchedAt,
        float[] embedding,
        String embeddingModel,
        Instant embeddedAt,
        String aiSummary,
        String detailedSummary
) {
}
