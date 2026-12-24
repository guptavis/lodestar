package com.lodestar.memory;

import com.lodestar.common.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Locale;

public enum MemoryCategory {
    PREFERENCE("preference"),
    GOAL("goal"),
    CONSTRAINT("constraint"),
    LEARNING("learning");

    private final String value;

    MemoryCategory(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static MemoryCategory from(String raw) {
        if (raw == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "category is required");
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (MemoryCategory category : values()) {
            if (category.value.equals(normalized)) {
                return category;
            }
        }
        throw new ApiException(HttpStatus.BAD_REQUEST,
                "category must be one of preference, goal, constraint, learning");
    }
}
