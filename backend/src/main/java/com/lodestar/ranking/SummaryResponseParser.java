package com.lodestar.ranking;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class SummaryResponseParser {

    private final ObjectMapper objectMapper;

    public SummaryResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<SummaryResult> parse(String json, Set<Long> allowedIds) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new RankingParseException("Model output is not valid JSON", ex);
        }
        if (root == null || root.isNull() || root.isMissingNode()) {
            throw new RankingParseException("Model output is empty");
        }
        JsonNode array = root.isArray() ? root : root.path("summaries");
        if (!array.isArray()) {
            throw new RankingParseException("Model output does not contain a summaries array");
        }
        List<SummaryResult> results = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (JsonNode node : array) {
            long id = node.path("article_id").asLong(0);
            String summary = node.path("summary").asText("").trim();
            if (id <= 0 || summary.isBlank()) {
                continue;
            }
            if (!allowedIds.contains(id) || !seen.add(id)) {
                continue;
            }
            results.add(new SummaryResult(id, truncate(summary, 1200)));
        }
        return results;
    }

    private String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
