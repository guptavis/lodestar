package com.lodestar.learning;

import com.lodestar.article.ArticleRepository;
import com.lodestar.common.ApiException;
import com.lodestar.memory.MemoryEventService;
import com.lodestar.memory.MemorySource;
import com.lodestar.popular.HackerNewsService;
import io.github.openspacedrepetition.State;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ReviewService {

    private final ArticleRepository articles;
    private final LearningQuestionRepository questions;
    private final ReviewCardRepository cards;
    private final ReviewLogRepository logs;
    private final LearningTrackRepository tracks;
    private final FsrsService fsrs;
    private final MasteryService mastery;
    private final RecallAttemptRepository attempts;
    private final Clock clock;
    private final MemoryEventService memoryEvents;

    public ReviewService(
            ArticleRepository articles,
            LearningQuestionRepository questions,
            ReviewCardRepository cards,
            ReviewLogRepository logs,
            LearningTrackRepository tracks,
            FsrsService fsrs,
            MasteryService mastery,
            RecallAttemptRepository attempts,
            Clock clock,
            MemoryEventService memoryEvents) {
        this.articles = articles;
        this.questions = questions;
        this.cards = cards;
        this.logs = logs;
        this.tracks = tracks;
        this.fsrs = fsrs;
        this.mastery = mastery;
        this.attempts = attempts;
        this.clock = clock;
        this.memoryEvents = memoryEvents;
    }

    public record Overview(int dueCount, Instant nextDueAt, int weakSpotCount) {
    }

    public record ReviewCardView(
            long questionId,
            String prompt,
            List<String> options,
            String sourceTitle,
            String sourceUrl,
            Long articleId,
            Instant dueAt,
            MasteryLevel masteryLevel) {
    }

    public record ReviewQueue(int dueCount, Instant nextDueAt, List<ReviewCardView> cards) {
    }

    public record PracticeQueue(int weakSpotCount, List<ReviewCardView> cards) {
    }

    public record MasteryCounts(int needsWork, int building, int solid) {
    }

    public record WeakArea(
            Long articleId,
            String title,
            MasteryLevel masteryLevel,
            int weakCount,
            int questionCount) {
    }

    public record RecallHealth(int weakSpotCount, MasteryCounts counts, List<WeakArea> weakAreas) {
    }

    public record AnswerResult(
            boolean correct,
            int correctIndex,
            String explanation,
            String sourceExcerpt,
            Instant nextDueAt,
            MasteryLevel masteryLevel) {
    }

    public Overview overview(UUID userId) {
        Instant now = clock.instant();
        List<CardMastery> state = cardsWithMastery(userId, now);
        return new Overview(
                cards.countDue(userId, now),
                cards.nextDueAt(userId, now).orElse(null),
                weakSpotCount(state, now));
    }

    public ReviewQueue queue(UUID userId, int limit) {
        Instant now = clock.instant();
        List<ReviewCardView> due = cardsWithMastery(userId, now).stream()
                .filter(card -> !card.card().dueAt().isAfter(now))
                .sorted(ReviewService::compareDuePriority)
                .limit(limit)
                .map(ReviewService::toView)
                .toList();
        return new ReviewQueue(
                cards.countDue(userId, now),
                cards.nextDueAt(userId, now).orElse(null),
                due);
    }

    public PracticeQueue practiceQueue(UUID userId, int limit) {
        Instant now = clock.instant();
        List<CardMastery> candidates = cardsWithMastery(userId, now).stream()
                .filter(card -> card.card().dueAt().isAfter(now))
                .filter(card -> card.mastery().level() == MasteryLevel.NEEDS_WORK)
                .sorted(Comparator.comparingInt((CardMastery card) -> card.mastery().score())
                        .thenComparing(card -> card.card().dueAt())
                        .thenComparingLong(card -> card.card().cardId()))
                .toList();
        return new PracticeQueue(
                candidates.size(),
                candidates.stream().limit(limit).map(ReviewService::toView).toList());
    }

    public RecallHealth recallHealth(UUID userId) {
        Instant now = clock.instant();
        List<CardMastery> state = cardsWithMastery(userId, now);
        int needsWork = (int) state.stream()
                .filter(card -> card.mastery().level() == MasteryLevel.NEEDS_WORK)
                .count();
        int building = (int) state.stream()
                .filter(card -> card.mastery().level() == MasteryLevel.BUILDING)
                .count();
        int solid = (int) state.stream()
                .filter(card -> card.mastery().level() == MasteryLevel.SOLID)
                .count();

        Map<Long, List<CardMastery>> byArticle = state.stream()
                .filter(card -> card.card().articleId() != null)
                .collect(Collectors.groupingBy(card -> card.card().articleId()));
        Map<Long, RecallAttemptRepository.ArticleQuestionSummary> summaries = attempts
                .articleQuestionSummaries(userId)
                .stream()
                .collect(Collectors.toMap(
                        RecallAttemptRepository.ArticleQuestionSummary::articleId,
                        summary -> summary));
        List<ArticleWeakness> weaknesses = new ArrayList<>();
        for (Map.Entry<Long, List<CardMastery>> entry : byArticle.entrySet()) {
            List<CardMastery> articleCards = entry.getValue();
            RecallAttemptRepository.ArticleQuestionSummary summary = summaries.get(entry.getKey());
            int questionCount = summary == null ? articleCards.size() : summary.questionCount();
            int totalScore = articleCards.stream().mapToInt(card -> card.mastery().score()).sum();
            int aggregateScore = questionCount == 0
                    ? 0
                    : (int) Math.round((double) totalScore / questionCount);
            MasteryLevel aggregateLevel = mastery.levelForScore(aggregateScore);
            int weakCount = (int) articleCards.stream()
                    .filter(card -> card.mastery().level() == MasteryLevel.NEEDS_WORK)
                    .count();
            if (weakCount == 0 && aggregateLevel != MasteryLevel.NEEDS_WORK) {
                continue;
            }
            String title = summary == null
                    ? articleCards.stream()
                            .map(card -> card.card().sourceTitle())
                            .filter(Objects::nonNull)
                            .findFirst()
                            .orElse("Untitled")
                    : summary.title();
            weaknesses.add(new ArticleWeakness(
                    new WeakArea(entry.getKey(), title, aggregateLevel, weakCount, questionCount),
                    aggregateScore));
        }
        weaknesses.sort(Comparator.comparingInt(ArticleWeakness::aggregateScore)
                .thenComparing(Comparator.comparingInt(
                        (ArticleWeakness weakness) -> weakness.area().weakCount()).reversed())
                .thenComparing(weakness -> weakness.area().title()));
        return new RecallHealth(
                weakSpotCount(state, now),
                new MasteryCounts(needsWork, building, solid),
                weaknesses.stream()
                        .limit(5)
                        .map(ArticleWeakness::area)
                        .toList());
    }

    @Transactional
    public AnswerResult answer(UUID userId, long questionId, Integer selectedIndex, boolean practice) {
        if (selectedIndex == null || selectedIndex < 0 || selectedIndex > 3) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "selectedIndex must be between 0 and 3");
        }
        LearningQuestion question = questions.findById(questionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Question not found"));
        ReviewCardState existing = cards.findByUserAndQuestionForUpdate(userId, questionId).orElse(null);
        if (existing == null && (practice || !canAccessQuestion(userId, question))) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Question not found");
        }

        Instant now = clock.instant();
        boolean correct = selectedIndex == question.correctIndex();
        if (practice) {
            attempts.insertPractice(existing.id(), userId, questionId, selectedIndex, correct, now);
            memoryEvents.recordEvent(userId, MemorySource.REVIEW);
            MasteryService.Mastery updated = mastery.masteryAt(
                    attempts.attemptsForQuestion(userId, questionId), now);
            return new AnswerResult(
                    correct,
                    question.correctIndex(),
                    question.explanation(),
                    question.sourceExcerpt(),
                    existing.dueAt(),
                    updated.level());
        }

        FsrsService.Schedule schedule = fsrs.review(existing, correct, now);
        int reps = existing == null ? 1 : existing.reps() + 1;
        int lapses = existing == null
                ? 0
                : existing.lapses() + (!correct && existing.state() == State.REVIEW ? 1 : 0);

        long cardId;
        if (existing == null) {
            cardId = cards.insert(
                    userId,
                    questionId,
                    schedule.state(),
                    schedule.step(),
                    schedule.stability(),
                    schedule.difficulty(),
                    schedule.dueAt(),
                    schedule.lastReviewAt(),
                    reps,
                    lapses);
        } else {
            cardId = existing.id();
            cards.update(
                    cardId,
                    schedule.state(),
                    schedule.step(),
                    schedule.stability(),
                    schedule.difficulty(),
                    schedule.dueAt(),
                    schedule.lastReviewAt(),
                    reps,
                    lapses);
        }
        logs.insert(
                cardId,
                userId,
                questionId,
                schedule.rating(),
                selectedIndex,
                correct,
                now,
                schedule.stability(),
                schedule.difficulty(),
                schedule.dueAt());
        if (question.articleId() != null) {
            tracks.markCompletedForArticle(userId, question.articleId());
        }
        memoryEvents.recordEvent(userId, MemorySource.REVIEW);
        MasteryService.Mastery updated = mastery.masteryAt(
                attempts.attemptsForQuestion(userId, questionId), now);
        return new AnswerResult(
                correct,
                question.correctIndex(),
                question.explanation(),
                question.sourceExcerpt(),
                schedule.dueAt(),
                updated.level());
    }

    private List<CardMastery> cardsWithMastery(UUID userId, Instant now) {
        Map<Long, List<MasteryService.Attempt>> byQuestion = attempts.attemptsByQuestion(userId);
        return cards.findAllForUser(userId).stream()
                .map(card -> new CardMastery(
                        card,
                        mastery.masteryAt(
                                byQuestion.getOrDefault(card.questionId(), List.of()), now)))
                .toList();
    }

    private int weakSpotCount(List<CardMastery> state, Instant now) {
        return (int) state.stream()
                .filter(card -> card.card().dueAt().isAfter(now))
                .filter(card -> card.mastery().level() == MasteryLevel.NEEDS_WORK)
                .count();
    }

    private static int compareDuePriority(CardMastery left, CardMastery right) {
        boolean leftWeak = left.mastery().level() == MasteryLevel.NEEDS_WORK;
        boolean rightWeak = right.mastery().level() == MasteryLevel.NEEDS_WORK;
        if (leftWeak != rightWeak) {
            return leftWeak ? -1 : 1;
        }
        if (leftWeak) {
            int byScore = Integer.compare(left.mastery().score(), right.mastery().score());
            if (byScore != 0) {
                return byScore;
            }
        }
        int byDue = left.card().dueAt().compareTo(right.card().dueAt());
        if (byDue != 0) {
            return byDue;
        }
        return Long.compare(left.card().cardId(), right.card().cardId());
    }

    private static ReviewCardView toView(CardMastery card) {
        return new ReviewCardView(
                card.card().questionId(),
                card.card().prompt(),
                card.card().options(),
                card.card().sourceTitle(),
                card.card().sourceUrl(),
                card.card().articleId(),
                card.card().dueAt(),
                card.mastery().level());
    }

    private boolean canAccessQuestion(UUID userId, LearningQuestion question) {
        return question.articleId() != null
                && articles.isSubscribedOrPublicFeed(
                        userId, question.articleId(), HackerNewsService.HN_RSS_URL);
    }

    private record CardMastery(
            ReviewCardRepository.DueReviewCard card,
            MasteryService.Mastery mastery) {
    }

    private record ArticleWeakness(WeakArea area, int aggregateScore) {
    }
}
