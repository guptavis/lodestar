package com.lodestar.feed;

import java.time.Instant;

public record Feed(
        long id,
        String feedUrl,
        String siteUrl,
        String title,
        String description,
        Instant lastPolledAt,
        String lastError,
        int consecutiveFailures,
        String etag,
        String lastModified,
        Instant createdAt
) {
    public boolean failing() {
        return consecutiveFailures >= 5;
    }
}
