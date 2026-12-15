package com.lodestar.popular;

import java.time.Instant;

public record PopularItem(
        String title,
        String url,
        int score,
        int comments,
        String domain,
        Instant submittedAt
) {
}
