package com.lodestar.auth;

import java.util.UUID;

public record User(
        UUID id,
        String provider,
        String providerSubject,
        String email,
        String name,
        String interestProfile,
        int profileVersion
) {
    public boolean onboarded() {
        return interestProfile != null && !interestProfile.isBlank();
    }
}
