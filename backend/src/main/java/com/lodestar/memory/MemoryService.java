package com.lodestar.memory;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.ApiException;
import com.lodestar.jobs.JobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class MemoryService {

    private static final int MAX_CONTENT_LENGTH = 500;
    private static final double MANUAL_CONFIDENCE = 1.0;

    private final MemoryRepository memories;
    private final MemoryEventService events;
    private final UserRepository users;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;

    public MemoryService(
            MemoryRepository memories,
            MemoryEventService events,
            UserRepository users,
            JobRepository jobs,
            ObjectMapper objectMapper) {
        this.memories = memories;
        this.events = events;
        this.users = users;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
    }

    public record MemoryItemView(
            long id,
            String category,
            String content,
            String source,
            Instant createdAt,
            Instant updatedAt,
            Instant lastReinforcedAt
    ) {
        static MemoryItemView from(MemoryItem item) {
            return new MemoryItemView(
                    item.id(),
                    item.category().value(),
                    item.content(),
                    item.source().value(),
                    item.createdAt(),
                    item.updatedAt(),
                    item.lastReinforcedAt());
        }
    }

    public record MemoryView(
            MemorySettings settings,
            List<MemoryItemView> items,
            Instant lastConsolidatedAt
    ) {
    }

    public MemoryView view(UUID userId) {
        return new MemoryView(
                memories.findSettings(userId),
                memories.findItems(userId).stream().map(MemoryItemView::from).toList(),
                memories.findLastConsolidatedAt(userId).orElse(null));
    }

    public MemoryItemView addItem(UUID userId, String category, String content) {
        MemoryCategory parsedCategory = MemoryCategory.from(category);
        String normalized = validateContent(content);
        MemoryItem item = memories.insertItem(
                userId, parsedCategory, normalized, MemorySource.MANUAL, MANUAL_CONFIDENCE);
        invalidateRanking(userId);
        return MemoryItemView.from(item);
    }

    public MemoryItemView updateItem(UUID userId, long itemId, String category, String content) {
        MemoryItem current = memories.findItem(userId, itemId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Memory not found"));
        MemoryCategory parsedCategory = category == null
                ? current.category()
                : MemoryCategory.from(category);
        String normalized = content == null
                ? current.content()
                : validateContent(content);
        MemoryItem updated = memories.updateItem(userId, itemId, parsedCategory, normalized)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Memory not found"));
        invalidateRanking(userId);
        return MemoryItemView.from(updated);
    }

    public void deleteItem(UUID userId, long itemId) {
        if (memories.deleteItem(userId, itemId) == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Memory not found");
        }
        invalidateRanking(userId);
    }

    public void clear(UUID userId) {
        if (memories.deleteAll(userId) > 0) {
            invalidateRanking(userId);
        }
    }

    public MemorySettings updateSettings(UUID userId, MemorySettings next) {
        MemorySettings previous = memories.findSettings(userId);
        MemorySettings saved = memories.upsertSettings(userId, next);
        if (previous.enabled() != saved.enabled()) {
            invalidateRanking(userId);
        }
        if (saved.enabled() && (!previous.enabled() || sourceEnabled(previous, saved))) {
            events.settingsChanged(userId);
        }
        return saved;
    }

    public void invalidateRanking(UUID userId) {
        users.bumpRankingVersion(userId);
        String payload = userIdPayload(userId);
        if (!jobs.existsActive("score_user_articles", payload)) {
            jobs.enqueue("score_user_articles", payload);
        }
    }

    public void recordConsolidation(UUID userId, Instant startedAt, List<MemoryCandidate> candidates) {
        List<MemoryItem> existing = memories.findItems(userId);
        boolean changed = false;
        for (MemoryCandidate candidate : candidates) {
            MemoryItem match = existing.stream()
                    .filter(item -> item.category() == candidate.category()
                            && normalizeKey(item.content()).equals(normalizeKey(candidate.content())))
                    .findFirst()
                    .orElse(null);
            if (match != null) {
                changed |= memories.reinforce(
                        userId, match.id(), candidate.source(), candidate.confidence()) > 0;
            } else {
                memories.insertItem(
                        userId,
                        candidate.category(),
                        candidate.content(),
                        candidate.source(),
                        candidate.confidence());
                changed = true;
            }
        }
        if (changed) {
            memories.prune(userId, 50);
            invalidateRanking(userId);
        }
        memories.markConsolidated(userId, startedAt);
    }

    private boolean sourceEnabled(MemorySettings previous, MemorySettings next) {
        return (next.learnFromFeedback() && !previous.learnFromFeedback())
                || (next.learnFromReading() && !previous.learnFromReading())
                || (next.learnFromChat() && !previous.learnFromChat())
                || (next.learnFromReview() && !previous.learnFromReview());
    }

    private String validateContent(String content) {
        if (content == null || content.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "content is required");
        }
        String normalized = content.trim();
        if (normalized.length() > MAX_CONTENT_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "content must be " + MAX_CONTENT_LENGTH + " characters or fewer");
        }
        return normalized;
    }

    private String normalizeKey(String content) {
        return content.trim().toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\s+", " ");
    }

    private String userIdPayload(UUID userId) {
        try {
            return objectMapper.writeValueAsString(Map.of("userId", userId.toString()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize score job payload", ex);
        }
    }
}
