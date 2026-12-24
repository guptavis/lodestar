package com.lodestar.learning;

import com.lodestar.article.ArticleRepository;
import com.lodestar.common.ApiException;
import com.lodestar.popular.HackerNewsService;
import io.github.openspacedrepetition.State;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ReviewService {

    private final ArticleRepository articles;
    private final LearningQuestionRepository questions;
    private final ReviewCardRepository cards;
    private final ReviewLogRepository logs;
    private final LearningTrackRepository tracks;
    private final FsrsService fsrs;
    private final Clock clock;

    public ReviewService(
            ArticleRepository articles,
            LearningQuestionRepository questions,
            ReviewCardRepository cards,
            ReviewLogRepository logs,
            LearningTrackRepository tracks,
            FsrsService fsrs,
            Clock clock) {
        this.articles = articles;
        this.questions = questions;
        this.cards = cards;
        this.logs = logs;
        this.tracks = tracks;
        this.fsrs = fsrs;
        this.clock = clock;
    }

    public record Overview(int dueCount, Instant nextDueAt) {
    }

    public record ReviewCardView(
            long questionId,
            String prompt,
            List<String> options,
            String sourceTitle,
            String sourceUrl,
            Long articleId,
            Instant dueAt) {
    }

    public record ReviewQueue(int dueCount, Instant nextDueAt, List<ReviewCardView> cards) {
    }

    public record AnswerResult(
            boolean correct,
            int correctIndex,
            String explanation,
            String sourceExcerpt,
            Instant nextDueAt) {
    }

    public Overview overview(UUID userId) {
        Instant now = clock.instant();
        return new Overview(cards.countDue(userId, now), cards.nextDueAt(userId, now).orElse(null));
    }

    public ReviewQueue queue(UUID userId, int limit) {
        Instant now = clock.instant();
        List<ReviewCardView> due = cards.findDue(userId, now, limit).stream()
                .map(card -> new ReviewCardView(
                        card.questionId(),
                        card.prompt(),
                        card.options(),
                        card.sourceTitle(),
                        card.sourceUrl(),
                        card.articleId(),
                        card.dueAt()))
                .toList();
        return new ReviewQueue(
                cards.countDue(userId, now),
                cards.nextDueAt(userId, now).orElse(null),
                due);
    }

    @Transactional
    public AnswerResult answer(UUID userId, long questionId, Integer selectedIndex) {
        if (selectedIndex == null || selectedIndex < 0 || selectedIndex > 3) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "selectedIndex must be between 0 and 3");
        }
        LearningQuestion question = questions.findById(questionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Question not found"));
        ReviewCardState existing = cards.findByUserAndQuestionForUpdate(userId, questionId).orElse(null);
        if (existing == null && !canAccessQuestion(userId, question)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Question not found");
        }

        Instant now = clock.instant();
        boolean correct = selectedIndex == question.correctIndex();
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
        return new AnswerResult(
                correct,
                question.correctIndex(),
                question.explanation(),
                question.sourceExcerpt(),
                schedule.dueAt());
    }

    private boolean canAccessQuestion(UUID userId, LearningQuestion question) {
        return question.articleId() != null
                && articles.isSubscribedOrPublicFeed(
                        userId, question.articleId(), HackerNewsService.HN_RSS_URL);
    }
}
