package com.lodestar.discovery;

import java.util.List;

public record DiscoveryCandidate(
        String title,
        String feedUrl,
        String siteUrl,
        String reason,
        boolean valid,
        String error,
        List<String> sampleTitles
) {
}
