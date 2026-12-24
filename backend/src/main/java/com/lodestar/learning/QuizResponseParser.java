package com.lodestar.learning;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class QuizResponseParser {

    private final ObjectMapper objectMapper;

    public QuizResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public List<GeneratedQuestion> parse(String json) {
        JsonNode root;
        try {
            root = objectMapper.readTree(json);
        } catch (Exception ex) {
            throw new QuizParseException("Quiz output is not valid JSON", ex);
        }
        if (root == null || root.isNull() || root.isMissingNode()) {
            throw new QuizParseException("Quiz output is empty");
        }
        JsonNode questions = root.path("questions");
        if (!questions.isArray() || questions.size() != 3) {
            throw new QuizParseException("Quiz output must contain exactly three questions");
        }
        List<GeneratedQuestion> result = new ArrayList<>();
        for (JsonNode node : questions) {
            String prompt = text(node, "prompt", 1000);
            if (prompt.isBlank()) {
                throw new QuizParseException("Question prompt is required");
            }
            JsonNode optionsNode = node.path("options");
            if (!optionsNode.isArray() || optionsNode.size() != 4) {
                throw new QuizParseException("Each question must have four options");
            }
            List<String> options = new ArrayList<>();
            Set<String> unique = new HashSet<>();
            for (JsonNode optionNode : optionsNode) {
                if (!optionNode.isTextual()) {
                    throw new QuizParseException("Each option must be text");
                }
                String option = optionNode.asText().trim();
                if (option.isBlank() || option.length() > 500 || !unique.add(option)) {
                    throw new QuizParseException("Each option must be unique and non-empty");
                }
                options.add(option);
            }
            JsonNode correctNode = node.path("correctIndex");
            if (!correctNode.isIntegralNumber()) {
                throw new QuizParseException("correctIndex must be an integer");
            }
            int correctIndex = correctNode.asInt();
            if (correctIndex < 0 || correctIndex > 3) {
                throw new QuizParseException("correctIndex must be between 0 and 3");
            }
            String explanation = text(node, "explanation", 2000);
            if (explanation.isBlank()) {
                throw new QuizParseException("Question explanation is required");
            }
            String sourceExcerpt = text(node, "sourceExcerpt", 1000);
            result.add(new GeneratedQuestion(
                    prompt,
                    options,
                    correctIndex,
                    explanation,
                    sourceExcerpt.isBlank() ? null : sourceExcerpt));
        }
        return result;
    }

    private String text(JsonNode node, String field, int maxLength) {
        JsonNode value = node.path(field);
        if (!value.isTextual()) {
            throw new QuizParseException(field + " must be text");
        }
        String text = value.asText().trim();
        if (text.length() > maxLength) {
            throw new QuizParseException(field + " is too long");
        }
        return text;
    }
}
