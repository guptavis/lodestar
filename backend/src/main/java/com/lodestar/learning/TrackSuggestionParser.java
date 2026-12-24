package com.lodestar.learning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class TrackSuggestionParser {

    private final ObjectMapper objectMapper;

    public TrackSuggestionParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public record GeneratedTrackSuggestion(long articleId, String reason) {
    }

    public List<GeneratedTrackSuggestion> parse(String json, Set<Long> allowedIds) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new TrackSuggestionParseException("Track suggestions are not valid JSON", ex);
        }
        if (root == null || !root.isObject()) {
            throw new TrackSuggestionParseException("Track suggestions must be a JSON object");
        }
        JsonNode suggestions = root.path("suggestions");
        if (!suggestions.isArray() || suggestions.size() > 4) {
            throw new TrackSuggestionParseException("Track suggestions must contain at most four items");
        }
        List<GeneratedTrackSuggestion> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (JsonNode node : suggestions) {
            if (!node.isObject()) {
                throw new TrackSuggestionParseException("Each suggestion must be an object");
            }
            JsonNode idNode = node.path("articleId");
            if (!idNode.isIntegralNumber()) {
                throw new TrackSuggestionParseException("articleId must be an integer");
            }
            long articleId = idNode.asLong();
            if (!allowedIds.contains(articleId)) {
                throw new TrackSuggestionParseException("Suggestion must reference a supplied stream article");
            }
            if (!seen.add(articleId)) {
                throw new TrackSuggestionParseException("Suggested article ids must be unique");
            }
            JsonNode reasonNode = node.path("reason");
            if (!reasonNode.isTextual()) {
                throw new TrackSuggestionParseException("Suggestion reason must be text");
            }
            String reason = reasonNode.asText().trim();
            if (reason.isBlank() || reason.length() > 500) {
                throw new TrackSuggestionParseException("Suggestion reason must be concise non-empty text");
            }
            result.add(new GeneratedTrackSuggestion(articleId, reason));
        }
        return result;
    }
}
