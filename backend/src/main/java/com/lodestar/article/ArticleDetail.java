package com.lodestar.article;

import java.time.Instant;

public record ArticleDetail(
        long articleId,
        String title,
        String link,
        String source,
        Instant publishedAt
) {
}
