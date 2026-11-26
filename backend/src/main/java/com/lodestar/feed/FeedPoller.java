package com.lodestar.feed;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.article.ArticleRepository;
import com.lodestar.fetch.FetchException;
import com.lodestar.fetch.HttpResult;
import com.lodestar.fetch.SafeHttpClient;
import com.lodestar.jobs.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
public class FeedPoller {

    private static final Logger log = LoggerFactory.getLogger(FeedPoller.class);

    private final FeedRepository feeds;
    private final ArticleRepository articles;
    private final SafeHttpClient http;
    private final FeedParser parser;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;

    public FeedPoller(
            FeedRepository feeds,
            ArticleRepository articles,
            SafeHttpClient http,
            FeedParser parser,
            JobRepository jobs,
            ObjectMapper objectMapper) {
        this.feeds = feeds;
        this.articles = articles;
        this.http = http;
        this.parser = parser;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
    }

    public record PollResult(int upserted, boolean notModified) {
    }

    public PollResult poll(long feedId) {
        Feed feed = feeds.findById(feedId)
                .orElseThrow(() -> new IllegalStateException("Feed " + feedId + " not found"));
        Map<String, String> headers = new HashMap<>();
        headers.put("Accept", "application/rss+xml, application/atom+xml, "
                + "application/xml, text/xml, */*");
        if (feed.etag() != null) {
            headers.put("If-None-Match", feed.etag());
        }
        if (feed.lastModified() != null) {
            headers.put("If-Modified-Since", feed.lastModified());
        }

        HttpResult response;
        ParsedFeed parsed;
        try {
            response = http.get(feed.feedUrl(), headers);
            if (response.status() == 304) {
                ensureEmbeddingJob(feedId);
                feeds.recordNotModified(feedId, Instant.now());
                return new PollResult(0, true);
            }
            if (response.status() != 200) {
                throw new FetchException("Feed returned HTTP " + response.status());
            }
            parsed = parser.parse(response.bodyAsString());
        } catch (RuntimeException ex) {
            recordFailure(feedId, ex);
            throw ex;
        }

        int upserted = 0;
        try {
            for (ParsedEntry entry : parsed.entries()) {
                articles.upsert(feedId, entry);
                upserted++;
            }
            ensureEmbeddingJob(feedId);
            feeds.recordSuccess(feedId, response.etag(), response.lastModified(), Instant.now());
        } catch (RuntimeException ex) {
            recordFailure(feedId, ex);
            throw ex;
        }
        log.info("Polled feed {}: {} entries", feedId, upserted);
        return new PollResult(upserted, false);
    }

    private void ensureEmbeddingJob(long feedId) {
        if (articles.countUnembedded(feedId) > 0) {
            String payload = payload(Map.of("feedId", feedId));
            if (!jobs.existsActive("embed_articles", payload)) {
                jobs.enqueue("embed_articles", payload);
            }
        }
    }

    private void recordFailure(long feedId, RuntimeException ex) {
        String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        try {
            feeds.recordFailure(feedId, truncate(message), Instant.now());
        } catch (RuntimeException recordEx) {
            ex.addSuppressed(recordEx);
        }
        log.warn("Poll failed for feed {}: {}", feedId, message);
    }

    private String payload(Map<String, Object> value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }

    private String truncate(String value) {
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }
}
