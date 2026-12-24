package com.lodestar.learning;

import java.time.Instant;
import java.util.UUID;

public record LearningTrack(
        long id,
        UUID userId,
        String title,
        String goal,
        Instant createdAt,
        Instant updatedAt
) {
}
