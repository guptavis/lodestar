package com.lodestar.memory;

import java.util.Locale;

public enum MemorySource {
    MANUAL("manual"),
    FEEDBACK("feedback"),
    READING("reading"),
    CHAT("chat"),
    REVIEW("review"),
    SYNTHESIS("synthesis");

    private final String value;

    MemorySource(String value) {
        this.value = value;
    }

    public String value() {
        return value;
    }

    public static MemorySource from(String raw) {
        if (raw == null) {
            return SYNTHESIS;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (MemorySource source : values()) {
            if (source.value.equals(normalized)) {
                return source;
            }
        }
        return SYNTHESIS;
    }
}
