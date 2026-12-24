package com.lodestar.memory;

import java.time.Instant;
import java.util.UUID;

public record MemoryItem(
        long id,
        UUID userId,
        MemoryCategory category,
        String content,
        MemorySource source,
        double confidence,
        Instant createdAt,
        Instant updatedAt,
        Instant lastReinforcedAt
) {
}
