package com.lodestar.common;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class InMemoryRateLimiter {

    private final ConcurrentHashMap<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    public void check(String key, int limit, Duration window) {
        Instant now = Instant.now();
        Deque<Instant> events = hits.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (events) {
            Instant cutoff = now.minus(window);
            while (!events.isEmpty() && events.peekFirst().isBefore(cutoff)) {
                events.removeFirst();
            }
            if (events.size() >= limit) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded");
            }
            events.addLast(now);
        }
    }
}
