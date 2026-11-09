package com.lodestar.feed;

import java.time.Instant;

public record ParsedEntry(
        String guid,
        String title,
        String link,
        String summary,
        String content,
        Instant publishedAt,
        String author
) {
}
