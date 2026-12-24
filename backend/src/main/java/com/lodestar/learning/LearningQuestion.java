package com.lodestar.learning;

import java.util.List;

public record LearningQuestion(
        long id,
        Long articleId,
        int position,
        String prompt,
        List<String> options,
        int correctIndex,
        String explanation,
        String sourceTitle,
        String sourceUrl,
        String sourceExcerpt
) {
}
