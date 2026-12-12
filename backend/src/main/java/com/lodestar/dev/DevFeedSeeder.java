package com.lodestar.dev;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.jobs.JobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@Profile("dev & !test")
public class DevFeedSeeder {

    private static final Logger log = LoggerFactory.getLogger(DevFeedSeeder.class);

    private record SeedFeed(String title, String feedUrl, String siteUrl) {
    }

    private static final List<SeedFeed> FEEDS = List.of(
            new SeedFeed("Simon Willison",
                    "https://simonwillison.net/atom/everything/", "https://simonwillison.net/"),
            new SeedFeed("Hamel Husain",
                    "https://hamel.dev/index.xml", "https://hamel.dev/"),
            new SeedFeed("Eugene Yan",
                    "https://eugeneyan.com/rss/", "https://eugeneyan.com/"),
            new SeedFeed("Chip Huyen",
                    "https://huyenchip.com/feed.xml", "https://huyenchip.com/"),
            new SeedFeed("Jason Liu (jxnl)",
                    "https://jxnl.co/feed_rss_created.xml", "https://jxnl.co/"),
            new SeedFeed("Latent Space (swyx)",
                    "https://www.latent.space/feed", "https://www.latent.space/"),
            new SeedFeed("AINews (smol.ai)",
                    "https://news.smol.ai/rss.xml", "https://news.smol.ai/"),
            new SeedFeed("The Pragmatic Engineer",
                    "https://newsletter.pragmaticengineer.com/feed", "https://newsletter.pragmaticengineer.com/"),
            new SeedFeed("Drew Breunig (context engineering)",
                    "https://www.dbreunig.com/feed.xml", "https://www.dbreunig.com/"));

    private final UserService users;
    private final FeedRepository feeds;
    private final SubscriptionRepository subscriptions;
    private final JobRepository jobs;
    private final ObjectMapper objectMapper;

    public DevFeedSeeder(
            UserService users,
            FeedRepository feeds,
            SubscriptionRepository subscriptions,
            JobRepository jobs,
            ObjectMapper objectMapper) {
        this.users = users;
        this.feeds = feeds;
        this.subscriptions = subscriptions;
        this.jobs = jobs;
        this.objectMapper = objectMapper;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void seed() {
        User user = users.devUser();
        int added = 0;
        for (SeedFeed feed : FEEDS) {
            long feedId = feeds.upsert(feed.feedUrl(), feed.siteUrl(), feed.title(), null);
            if (subscriptions.subscribe(user.id(), feedId)) {
                enqueuePoll(feedId);
                added++;
            }
        }
        log.info("Seeded {} dev feed subscriptions", added);
    }

    private void enqueuePoll(long feedId) {
        try {
            String payload = objectMapper.writeValueAsString(Map.of("feedId", feedId));
            if (!jobs.existsActive("poll_feed", payload)) {
                jobs.enqueue("poll_feed", payload);
            }
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize poll job payload", ex);
        }
    }
}
