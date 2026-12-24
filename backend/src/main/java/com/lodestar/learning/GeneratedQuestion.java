package com.lodestar.learning;

import java.util.List;

public record GeneratedQuestion(
        String prompt,
        List<String> options,
        int correctIndex,
        String explanation,
        String sourceExcerpt
) {
}
