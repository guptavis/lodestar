package com.lodestar.learning;

import io.github.openspacedrepetition.State;

import java.time.Instant;
import java.util.UUID;

public record ReviewCardState(
        long id,
        UUID userId,
        long questionId,
        State state,
        Integer step,
        Double stability,
        Double difficulty,
        Instant dueAt,
        Instant lastReviewAt,
        int reps,
        int lapses
) {
}
