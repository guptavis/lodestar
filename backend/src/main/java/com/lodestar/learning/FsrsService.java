package com.lodestar.learning;

import io.github.openspacedrepetition.Card;
import io.github.openspacedrepetition.CardAndReviewLog;
import io.github.openspacedrepetition.Rating;
import io.github.openspacedrepetition.Scheduler;
import io.github.openspacedrepetition.State;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class FsrsService {

    private final Scheduler scheduler;

    public FsrsService(Scheduler scheduler) {
        this.scheduler = scheduler;
    }

    public record Schedule(
            State state,
            Integer step,
            double stability,
            double difficulty,
            Instant dueAt,
            Instant lastReviewAt,
            int rating
    ) {
    }

    public Schedule review(ReviewCardState existing, boolean correct, Instant now) {
        Rating rating = correct ? Rating.GOOD : Rating.AGAIN;
        Card.Builder builder = Card.builder()
                .state(existing == null ? State.LEARNING : existing.state())
                .step(existing == null ? Integer.valueOf(0) : existing.step())
                .stability(existing == null ? null : existing.stability())
                .difficulty(existing == null ? null : existing.difficulty())
                .due(existing == null ? now : existing.dueAt())
                .lastReview(existing == null ? null : existing.lastReviewAt())
                .cardId(existing == null ? 0 : (int) existing.id());
        CardAndReviewLog result = scheduler.reviewCard(builder.build(), rating, now);
        Card card = result.card();
        return new Schedule(
                card.getState(),
                card.getStep(),
                card.getStability(),
                card.getDifficulty(),
                card.getDue(),
                card.getLastReview() == null ? now : card.getLastReview(),
                rating.getValue());
    }
}
