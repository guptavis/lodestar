package com.lodestar.ranking;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class RankingResponseParser {

    private final ObjectMapper objectMapper;

    public RankingResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<ScoreResult> parse(String json, Set<Long> allowedIds) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new RankingParseException("Model output is not valid JSON", ex);
        }
        if (root == null || root.isNull() || root.isMissingNode()) {
            throw new RankingParseException("Model output is empty");
        }
        JsonNode array = root.isArray() ? root : root.path("scores");
        if (!array.isArray()) {
            throw new RankingParseException("Model output does not contain a scores array");
        }
        List<ScoreResult> results = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (JsonNode node : array) {
            long id = node.path("article_id").asLong(0);
            int relevance = node.path("relevance").asInt(-1);
            String reason = node.path("reason").asText("").trim();
            String summary = node.path("summary").asText("").trim();
            if (id <= 0 || relevance < 0 || relevance > 100
                    || reason.isBlank() || summary.isBlank()) {
                throw new RankingParseException("Model output has an invalid score entry");
            }
            if (!allowedIds.contains(id) || !seen.add(id)) {
                continue;
            }
            results.add(new ScoreResult(id, relevance, truncate(reason, 500), truncate(summary, 1200)));
        }
        if (results.isEmpty()) {
            throw new RankingParseException("Model output contained no usable scores");
        }
        return results;
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
