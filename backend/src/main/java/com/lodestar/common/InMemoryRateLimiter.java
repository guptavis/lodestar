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
        boolean[] rejected = new boolean[1];
        hits.compute(key, (ignored, existing) -> {
            Instant now = Instant.now();
            Instant cutoff = now.minus(window);
            Deque<Instant> events = existing == null ? new ArrayDeque<>() : existing;
            while (!events.isEmpty() && events.peekFirst().isBefore(cutoff)) {
                events.removeFirst();
            }
            if (events.size() >= limit) {
                rejected[0] = true;
                return events.isEmpty() ? null : events;
            }
            events.addLast(now);
            return events;
        });
        if (rejected[0]) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded");
        }
    }
}
