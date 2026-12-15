package com.lodestar.popular;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.fetch.HttpResult;
import com.lodestar.fetch.SafeHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@Service
public class HackerNewsService {

    private static final Logger log = LoggerFactory.getLogger(HackerNewsService.class);
    private static final String HN_BASE = "https://hacker-news.firebaseio.com/v0";
    private static final int MAX_STORIES = 30;
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private final SafeHttpClient http;
    private final ObjectMapper objectMapper;

    private volatile List<PopularItem> cached = List.of();
    private volatile Instant cachedAt = Instant.EPOCH;

    public HackerNewsService(SafeHttpClient http, ObjectMapper objectMapper) {
        this.http = http;
        this.objectMapper = objectMapper;
    }

    public List<PopularItem> popular() {
        if (Duration.between(cachedAt, Instant.now()).compareTo(CACHE_TTL) < 0) {
            return cached;
        }
        try {
            List<PopularItem> fresh = fetch();
            if (!fresh.isEmpty()) {
                cached = fresh;
                cachedAt = Instant.now();
            }
            return cached;
        } catch (RuntimeException ex) {
            log.warn("Could not fetch HN best stories: {}", ex.getMessage());
            return cached;
        }
    }

    private List<PopularItem> fetch() {
        List<Long> ids = fetchIds();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<PopularItem>> futures = ids.stream()
                    .limit(MAX_STORIES)
                    .map(id -> executor.submit(() -> fetchItem(id)))
                    .toList();
            List<PopularItem> items = new ArrayList<>();
            for (Future<PopularItem> future : futures) {
                try {
                    PopularItem item = future.get();
                    if (item != null) {
                        items.add(item);
                    }
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted fetching HN items", ex);
                } catch (ExecutionException ex) {
                    // skip individual failures
                }
            }
            return items;
        }
    }

    private List<Long> fetchIds() {
        HttpResult response = http.get(HN_BASE + "/beststories.json", Map.of());
        if (response.status() != 200) {
            throw new IllegalStateException("HN beststories returned " + response.status());
        }
        try {
            JsonNode root = objectMapper.readTree(response.bodyAsString());
            List<Long> ids = new ArrayList<>();
            if (root != null && root.isArray()) {
                for (JsonNode node : root) {
                    if (node.canConvertToLong()) {
                        ids.add(node.asLong());
                    }
                }
            }
            return ids;
        } catch (Exception ex) {
            throw new IllegalStateException("Invalid HN beststories response", ex);
        }
    }

    private PopularItem fetchItem(long id) {
        try {
            HttpResult response = http.get(HN_BASE + "/item/" + id + ".json", Map.of());
            if (response.status() != 200) {
                return null;
            }
            JsonNode item = objectMapper.readTree(response.bodyAsString());
            String title = item.path("title").asText("").trim();
            String url = item.path("url").asText("").trim();
            if (title.isBlank() || !isHttp(url)) {
                return null;
            }
            int score = item.path("score").asInt(0);
            int comments = item.path("descendants").asInt(0);
            long time = item.path("time").asLong(0);
            return new PopularItem(title, url, score, comments, domain(url),
                    time == 0 ? null : Instant.ofEpochSecond(time));
        } catch (Exception ex) {
            return null;
        }
    }

    private boolean isHttp(String url) {
        try {
            String scheme = URI.create(url).getScheme();
            return scheme != null
                    && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private String domain(String url) {
        try {
            String host = URI.create(url).getHost();
            if (host == null) {
                return null;
            }
            String lower = host.toLowerCase(Locale.ROOT);
            return lower.startsWith("www.") ? lower.substring(4) : lower;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
