package com.lodestar.schedule;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.config.AppProperties;
import com.lodestar.feed.FeedRepository;
import com.lodestar.jobs.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;

@Component
public class FeedPollScheduler {

    private static final Logger log = LoggerFactory.getLogger(FeedPollScheduler.class);

    private final FeedRepository feeds;
    private final JobRepository jobs;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    public FeedPollScheduler(
            FeedRepository feeds,
            JobRepository jobs,
            AppProperties properties,
            ObjectMapper objectMapper) {
        this.feeds = feeds;
        this.jobs = jobs;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void pollOnStartup() {
        enqueueDueFeeds();
    }

    @Scheduled(
            fixedDelayString = "${app.poll-interval-ms:3600000}",
            initialDelayString = "${app.poll-initial-delay-ms:60000}")
    public void pollOnSchedule() {
        enqueueDueFeeds();
    }

    public int enqueueDueFeeds() {
        Instant cutoff = Instant.now().minusMillis(properties.pollIntervalMs());
        int enqueued = 0;
        for (Long feedId : feeds.findPollable(cutoff)) {
            String payload = payload(feedId);
            if (!jobs.existsPending("poll_feed", payload)) {
                jobs.enqueue("poll_feed", payload);
                enqueued++;
            }
        }
        if (enqueued > 0) {
            log.info("Enqueued {} feed polls", enqueued);
        }
        return enqueued;
    }

    private String payload(long feedId) {
        try {
            return objectMapper.writeValueAsString(Map.of("feedId", feedId));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize job payload", ex);
        }
    }
}
