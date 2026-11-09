package com.lodestar.feed;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.common.ApiException;
import com.lodestar.common.InMemoryRateLimiter;
import com.lodestar.fetch.FetchException;
import com.lodestar.fetch.HttpResult;
import com.lodestar.fetch.SafeHttpClient;
import com.lodestar.jobs.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class FeedService {

    private static final Logger log = LoggerFactory.getLogger(FeedService.class);
    private static final int ADDITIONS_PER_HOUR = 10;

    private final FeedRepository feeds;
    private final SubscriptionRepository subscriptions;
    private final SafeHttpClient http;
    private final FeedParser parser;
    private final JobRepository jobs;
    private final InMemoryRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactions;

    public FeedService(
            FeedRepository feeds,
            SubscriptionRepository subscriptions,
            SafeHttpClient http,
            FeedParser parser,
            JobRepository jobs,
            InMemoryRateLimiter rateLimiter,
            ObjectMapper objectMapper,
            TransactionTemplate transactions) {
        this.feeds = feeds;
        this.subscriptions = subscriptions;
        this.http = http;
        this.parser = parser;
        this.jobs = jobs;
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
        this.transactions = transactions;
    }

    public record AddResult(Feed feed, boolean createdSubscription) {
    }

    private record SubscriptionOutcome(long feedId, boolean created) {
    }

    public AddResult add(UUID userId, String rawUrl) {
        String url = rawUrl.trim();
        rateLimiter.check("feed-add:" + userId, ADDITIONS_PER_HOUR, Duration.ofHours(1));
        HttpResult response;
        try {
            response = http.get(url, Map.of(
                    "Accept", "application/rss+xml, application/atom+xml, "
                            + "application/xml, text/xml, */*"));
        } catch (FetchException ex) {
            log.warn("Could not fetch feed URL {}", url, ex);
            throw new ApiException(HttpStatus.BAD_REQUEST, "Could not fetch feed URL");
        }
        if (response.status() != 200) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Feed URL returned HTTP " + response.status());
        }
        ParsedFeed parsed;
        try {
            parsed = parser.parse(response.bodyAsString());
        } catch (FeedParseException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "URL is not a valid RSS or Atom feed");
        }
        SubscriptionOutcome outcome = transactions.execute(status -> {
            long feedId = feeds.upsert(url, parsed.siteUrl(), parsed.title(), parsed.description());
            boolean created = subscriptions.subscribe(userId, feedId);
            if (created) {
                String body = payload(Map.of("feedId", feedId));
                if (!jobs.existsPending("poll_feed", body)) {
                    jobs.enqueue("poll_feed", body);
                }
            }
            return new SubscriptionOutcome(feedId, created);
        });
        return new AddResult(feeds.findById(outcome.feedId()).orElseThrow(), outcome.created());
    }

    public List<Feed> list(UUID userId) {
        return subscriptions.findForUser(userId);
    }

    public void unsubscribe(UUID userId, long feedId) {
        if (!subscriptions.unsubscribe(userId, feedId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Subscription not found");
        }
    }

    private String payload(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }
}
