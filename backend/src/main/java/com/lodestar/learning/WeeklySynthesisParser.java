package com.lodestar.learning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class WeeklySynthesisParser {

    private final ObjectMapper objectMapper;

    public WeeklySynthesisParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public WeeklySynthesis parse(String json) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new WeeklySynthesisParseException("Weekly synthesis is not valid JSON", ex);
        }
        if (root == null || !root.isObject()) {
            throw new WeeklySynthesisParseException("Weekly synthesis must be a JSON object");
        }
        String headline = text(root, "headline", 200);
        String overview = text(root, "overview", 2000);

        JsonNode themesNode = root.path("themes");
        if (!themesNode.isArray() || themesNode.size() < 1 || themesNode.size() > 4) {
            throw new WeeklySynthesisParseException("Weekly synthesis must contain one to four themes");
        }
        List<WeeklySynthesis.Theme> themes = new ArrayList<>();
        Set<String> themeTitles = new HashSet<>();
        for (JsonNode node : themesNode) {
            if (!node.isObject()) {
                throw new WeeklySynthesisParseException("Each theme must be an object");
            }
            String title = text(node, "title", 120);
            if (!themeTitles.add(title)) {
                throw new WeeklySynthesisParseException("Theme titles must be unique");
            }
            themes.add(new WeeklySynthesis.Theme(title, text(node, "summary", 600)));
        }

        JsonNode connectionsNode = root.path("connections");
        if (!connectionsNode.isArray() || connectionsNode.size() < 1 || connectionsNode.size() > 4) {
            throw new WeeklySynthesisParseException("Weekly synthesis must contain one to four connections");
        }
        List<String> connections = new ArrayList<>();
        for (JsonNode node : connectionsNode) {
            if (!node.isTextual()) {
                throw new WeeklySynthesisParseException("Each connection must be text");
            }
            String connection = node.asText().trim();
            if (connection.isBlank() || connection.length() > 500) {
                throw new WeeklySynthesisParseException("Each connection must be concise non-empty text");
            }
            connections.add(connection);
        }

        return new WeeklySynthesis(
                headline,
                overview,
                themes,
                connections,
                text(root, "nextQuestion", 500));
    }

    private String text(JsonNode node, String field, int maxLength) {
        JsonNode value = node.path(field);
        if (!value.isTextual()) {
            throw new WeeklySynthesisParseException(field + " must be text");
        }
        String text = value.asText().trim();
        if (text.isBlank() || text.length() > maxLength) {
            throw new WeeklySynthesisParseException(field + " must be non-empty and concise");
        }
        return text;
    }
}
