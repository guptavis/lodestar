package com.lodestar.auth;

public record MeResponse(
        String id,
        String email,
        String name,
        String interestProfile,
        boolean onboarded,
        int profileVersion
) {
    public static MeResponse from(User user) {
        return new MeResponse(
                user.id().toString(),
                user.email(),
                user.name(),
                user.interestProfile(),
                user.onboarded(),
                user.profileVersion());
    }
}
