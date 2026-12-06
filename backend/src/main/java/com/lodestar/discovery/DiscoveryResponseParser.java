package com.lodestar.discovery;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

@Component
public class DiscoveryResponseParser {

    private final ObjectMapper objectMapper;

    public DiscoveryResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<ProposedFeed> parse(String json) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new DiscoveryParseException("Model output is not valid JSON", ex);
        }
        if (root == null || root.isNull() || root.isMissingNode()) {
            throw new DiscoveryParseException("Model output is empty");
        }
        JsonNode array = root.isArray() ? root : root.path("feeds");
        if (!array.isArray()) {
            throw new DiscoveryParseException("Model output does not contain a feeds array");
        }
        List<ProposedFeed> feeds = new ArrayList<>();
        for (JsonNode node : array) {
            String title = node.path("title").asText("").trim();
            String feedUrl = node.path("feed_url").asText("").trim();
            String siteUrl = node.path("site_url").asText("").trim();
            String reason = node.path("reason").asText("").trim();
            if (title.isBlank() || !isHttp(feedUrl)) {
                continue;
            }
            feeds.add(new ProposedFeed(
                    truncate(title, 200),
                    feedUrl,
                    siteUrl.isBlank() ? null : truncate(siteUrl, 2048),
                    truncate(reason, 500)));
        }
        if (feeds.isEmpty()) {
            throw new DiscoveryParseException("Model output contained no usable feeds");
        }
        return feeds;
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

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
