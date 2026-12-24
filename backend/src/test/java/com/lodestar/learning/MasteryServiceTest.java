package com.lodestar.learning;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MasteryServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");

    private final MasteryService mastery = new MasteryService();

    @Test
    void marksUnseenQuestionAsNew() {
        MasteryService.Mastery result = mastery.masteryAt(List.of(), NOW);

        assertThat(result.score()).isZero();
        assertThat(result.level()).isEqualTo(MasteryLevel.NEW);
    }

    @Test
    void oneCorrectAnswerStillNeedsWork() {
        MasteryService.Mastery result = mastery.masteryAt(
                List.of(new MasteryService.Attempt(true, NOW)), NOW);

        assertThat(result.score()).isEqualTo(44);
        assertThat(result.level()).isEqualTo(MasteryLevel.NEEDS_WORK);
    }

    @Test
    void twoCorrectAnswersReachBuilding() {
        MasteryService.Mastery result = mastery.masteryAt(
                List.of(
                        new MasteryService.Attempt(true, NOW),
                        new MasteryService.Attempt(true, NOW)),
                NOW);

        assertThat(result.score()).isEqualTo(56);
        assertThat(result.level()).isEqualTo(MasteryLevel.BUILDING);
    }

    @Test
    void repeatedCorrectAnswersReachSolid() {
        MasteryService.Mastery result = mastery.masteryAt(
                successfulAttempts(6, NOW), NOW);

        assertThat(result.score()).isEqualTo(77);
        assertThat(result.level()).isEqualTo(MasteryLevel.SOLID);
    }

    @Test
    void olderSuccessDecaysAndNeedsWorkAgain() {
        List<MasteryService.Attempt> attempts = successfulAttempts(3, NOW.minusSeconds(60L * 86_400));

        assertThat(mastery.masteryAt(attempts, NOW.minusSeconds(60L * 86_400)).score()).isEqualTo(64);
        MasteryService.Mastery decayed = mastery.masteryAt(attempts, NOW);
        assertThat(decayed.score()).isEqualTo(40);
        assertThat(decayed.level()).isEqualTo(MasteryLevel.NEEDS_WORK);
    }

    @Test
    void recentIncorrectAnswerCapsScoreBelowNeedsWorkThreshold() {
        List<MasteryService.Attempt> attempts = new ArrayList<>(successfulAttempts(4, NOW));
        attempts.add(new MasteryService.Attempt(false, NOW));

        MasteryService.Mastery result = mastery.masteryAt(attempts, NOW);

        assertThat(result.score()).isEqualTo(49);
        assertThat(result.level()).isEqualTo(MasteryLevel.NEEDS_WORK);
    }

    @Test
    void aLaterCorrectAnswerCanRecoverFromAPriorMiss() {
        Instant start = NOW.minusSeconds(2L * 86_400);
        List<MasteryService.Attempt> attempts = new ArrayList<>(successfulAttempts(4, start));
        attempts.add(new MasteryService.Attempt(false, NOW.minusSeconds(86_400)));
        attempts.add(new MasteryService.Attempt(true, NOW));

        MasteryService.Mastery result = mastery.masteryAt(attempts, NOW);

        assertThat(result.score()).isEqualTo(65);
        assertThat(result.level()).isEqualTo(MasteryLevel.BUILDING);
    }

    private static List<MasteryService.Attempt> successfulAttempts(int count, Instant at) {
        List<MasteryService.Attempt> attempts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            attempts.add(new MasteryService.Attempt(true, at));
        }
        return attempts;
    }
}
