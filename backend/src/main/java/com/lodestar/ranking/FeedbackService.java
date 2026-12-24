package com.lodestar.ranking;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.article.ArticleRepository;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.ApiException;
import com.lodestar.common.InMemoryRateLimiter;
import com.lodestar.jobs.JobRepository;
import com.lodestar.memory.MemoryEventService;
import com.lodestar.memory.MemorySource;
import com.lodestar.popular.HackerNewsService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class FeedbackService {

    private static final int FEEDBACK_PER_MINUTE = 60;
    private static final int SYNTHESIS_START = 20;
    private static final int SYNTHESIS_STEP = 10;
    private static final Set<String> ACTIONS = Set.of("like", "dislike", "hide", "none");

    private final FeedbackRepository feedback;
    private final InterestThemeRepository themes;
    private final InMemoryRateLimiter rateLimiter;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;
    private final ArticleRepository articles;
    private final UserRepository users;
    private final MemoryEventService memoryEvents;

    public FeedbackService(
            FeedbackRepository feedback,
            InterestThemeRepository themes,
            InMemoryRateLimiter rateLimiter,
            JobRepository jobs,
            ObjectMapper objectMapper,
            ArticleRepository articles,
            UserRepository users,
            MemoryEventService memoryEvents) {
        this.feedback = feedback;
        this.themes = themes;
        this.rateLimiter = rateLimiter;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
        this.articles = articles;
        this.users = users;
        this.memoryEvents = memoryEvents;
    }

    public void apply(UUID userId, long articleId, String action) {
        if (action == null || !ACTIONS.contains(action)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "action must be one of like, dislike, hide, none");
        }
        rateLimiter.check("feedback:" + userId, FEEDBACK_PER_MINUTE, Duration.ofMinutes(1));
        if (!articles.isSubscribedOrPublicFeed(userId, articleId, HackerNewsService.HN_RSS_URL)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Article not found");
        }
        if ("none".equals(action)) {
            feedback.remove(userId, articleId);
        } else {
            feedback.upsert(userId, articleId, action);
            if ("like".equals(action) || "dislike".equals(action)) {
                maybeEnqueueThemeSynthesis(userId);
                memoryEvents.recordEvent(userId, MemorySource.FEEDBACK);
            }
        }
        users.bumpRankingVersion(userId);
        enqueueIfAbsent("recompute_taste", userId);
        enqueueIfAbsent("score_user_articles", userId);
    }

    private void maybeEnqueueThemeSynthesis(UUID userId) {
        int total = themes.countFeedback(userId);
        int last = themes.findThemes(userId)
                .map(InterestThemeRepository.Themes::feedbackCount)
                .orElse(0);
        if (total >= SYNTHESIS_START && total - last >= SYNTHESIS_STEP) {
            enqueueIfAbsent("synthesize_interest_themes", userId);
        }
    }

    private void enqueueIfAbsent(String type, UUID userId) {
        String payload = payload(userId);
        if (!jobs.existsActive(type, payload)) {
            jobs.enqueue(type, payload);
        }
    }

    private String payload(UUID userId) {
        try {
            return objectMapper.writeValueAsString(Map.of("userId", userId.toString()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }
}
