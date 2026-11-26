package com.lodestar.ranking;

public record ScoreResult(long articleId, int relevance, String reason, String summary) {
}
