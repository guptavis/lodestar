package com.lodestar.auth;

import java.util.List;

public record MeResponse(
        String id,
        String email,
        String name,
        String interestProfile,
        boolean onboarded,
        int profileVersion,
        List<String> likedThemes,
        List<String> dislikedThemes
) {
    public static MeResponse from(User user, List<String> likedThemes, List<String> dislikedThemes) {
        return new MeResponse(
                user.id().toString(),
                user.email(),
                user.name(),
                user.interestProfile(),
                user.onboarded(),
                user.profileVersion(),
                likedThemes,
                dislikedThemes);
    }
}
