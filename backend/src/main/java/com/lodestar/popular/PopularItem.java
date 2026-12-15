package com.lodestar.popular;

import java.time.Instant;

public record PopularItem(
        long articleId,
        String title,
        String url,
        int score,
        int comments,
        String domain,
        Instant submittedAt
) {
}
