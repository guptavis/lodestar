package com.lodestar.memory;

public record MemorySettings(
        boolean enabled,
        boolean learnFromFeedback,
        boolean learnFromReading,
        boolean learnFromChat,
        boolean learnFromReview,
        boolean weeklyReflection
) {
    public static MemorySettings defaults() {
        return new MemorySettings(true, true, true, true, true, true);
    }

    public boolean allows(MemorySource source) {
        return switch (source) {
            case FEEDBACK -> learnFromFeedback;
            case READING -> learnFromReading;
            case CHAT -> learnFromChat;
            case REVIEW -> learnFromReview;
            case MANUAL, SYNTHESIS -> true;
        };
    }
}
