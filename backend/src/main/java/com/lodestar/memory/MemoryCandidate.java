package com.lodestar.memory;

public record MemoryCandidate(
        MemoryCategory category,
        String content,
        MemorySource source,
        double confidence
) {
}
