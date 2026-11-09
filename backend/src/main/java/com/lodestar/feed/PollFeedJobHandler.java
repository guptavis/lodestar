package com.lodestar.feed;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandler;
import org.springframework.stereotype.Component;

@Component
public class PollFeedJobHandler implements JobHandler {

    private final FeedPoller poller;
    private final ObjectMapper objectMapper;

    public PollFeedJobHandler(FeedPoller poller, ObjectMapper objectMapper) {
        this.poller = poller;
        this.objectMapper = objectMapper;
    }

    @Override
    public String type() {
        return "poll_feed";
    }

    @Override
    public void handle(Job job) {
        try {
            JsonNode payload = objectMapper.readTree(job.payload());
            long feedId = payload.path("feedId").asLong(0);
            if (feedId <= 0) {
                throw new IllegalArgumentException("poll_feed payload is missing feedId");
            }
            poller.poll(feedId);
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid poll_feed payload", ex);
        }
    }
}
