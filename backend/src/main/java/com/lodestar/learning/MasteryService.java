package com.lodestar.learning;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class MasteryService {

    private static final double HALF_LIFE_DAYS = 30.0;
    private static final double MILLIS_PER_DAY = 86_400_000.0;

    public record Attempt(boolean correct, Instant attemptedAt) {
    }

    public record Mastery(int score, MasteryLevel level) {
    }

    public Mastery masteryAt(List<Attempt> attempts, Instant now) {
        if (attempts.isEmpty()) {
            return new Mastery(0, MasteryLevel.NEW);
        }

        double weightedTotal = 0;
        double weightedCorrect = 0;
        Instant latestAt = null;
        boolean latestCorrect = true;
        for (Attempt attempt : attempts) {
            double ageDays = Math.max(
                    0, Duration.between(attempt.attemptedAt(), now).toMillis() / MILLIS_PER_DAY);
            double weight = Math.pow(0.5, ageDays / HALF_LIFE_DAYS);
            weightedTotal += weight;
            if (attempt.correct()) {
                weightedCorrect += weight;
            }
            if (latestAt == null || !attempt.attemptedAt().isBefore(latestAt)) {
                latestAt = attempt.attemptedAt();
                latestCorrect = attempt.correct();
            }
        }

        double accuracy = (weightedCorrect + 1) / (weightedTotal + 2);
        double confidence = weightedTotal / (weightedTotal + 2);
        int raw = (int) Math.round(100 * accuracy * (0.5 + 0.5 * confidence));
        int score = latestCorrect ? raw : Math.min(raw, 49);
        return new Mastery(score, levelForScore(score));
    }

    public MasteryLevel levelForScore(int score) {
        if (score < 50) {
            return MasteryLevel.NEEDS_WORK;
        }
        if (score < 75) {
            return MasteryLevel.BUILDING;
        }
        return MasteryLevel.SOLID;
    }
}
