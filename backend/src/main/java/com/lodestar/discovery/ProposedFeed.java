package com.lodestar.discovery;

public record ProposedFeed(
        String title,
        String feedUrl,
        String siteUrl,
        String reason
) {
}
