package com.lodestar.feed;

import java.util.List;

public record ParsedFeed(
        String title,
        String siteUrl,
        String description,
        List<ParsedEntry> entries
) {
}
