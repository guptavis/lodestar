package com.lodestar.jobs;

import java.time.Instant;

public record Job(
        long id,
        String type,
        String payload,
        String status,
        int attempts,
        Instant runAt,
        Instant lockedAt,
        String lockedBy,
        String lastError,
        Instant createdAt
) {
}
