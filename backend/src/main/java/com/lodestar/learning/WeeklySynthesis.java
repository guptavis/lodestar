package com.lodestar.learning;

import java.util.List;

public record WeeklySynthesis(
        String headline,
        String overview,
        List<Theme> themes,
        List<String> connections,
        String nextQuestion
) {
    public record Theme(String title, String summary) {
    }
}
