package com.lodestar.auth;

import com.lodestar.common.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class UserService {

    private static final UUID DEV_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    public User upsertOidc(String subject, String email, String name) {
        return users.upsert(UUID.randomUUID(), "google", subject, email, name);
    }

    public User devUser() {
        return users.upsert(DEV_USER_ID, "dev", "dev-user", "dev@lodestar.local", "Dev User");
    }

    public User currentUser(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof User user) {
            return users.findById(user.id()).orElseThrow(
                    () -> new ApiException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
        }
        if (principal instanceof OidcUser oidcUser) {
            return users.findByProviderAndSubject("google", oidcUser.getSubject()).orElseThrow(
                    () -> new ApiException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
        }
        throw new ApiException(HttpStatus.UNAUTHORIZED, "Unsupported authentication principal");
    }

    public void delete(UUID userId) {
        users.delete(userId);
    }
}
