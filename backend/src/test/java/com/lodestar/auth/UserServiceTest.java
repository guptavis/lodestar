package com.lodestar.auth;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserServiceTest {

    @Test
    void resolvesOidcPrincipalThroughRepository() {
        UserRepository repository = mock(UserRepository.class);
        User stored = new User(UUID.randomUUID(), "google", "sub-1", "user@example.com", "User", null, 1);
        when(repository.findByProviderAndSubject("google", "sub-1")).thenReturn(Optional.of(stored));
        UserService service = new UserService(repository);

        DefaultOidcUser principal = new DefaultOidcUser(
                List.of(),
                new OidcIdToken(
                        "token",
                        Instant.now(),
                        Instant.now().plusSeconds(60),
                        Map.of("sub", "sub-1")));
        Authentication authentication =
                UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of());

        assertThat(service.currentUser(authentication)).isSameAs(stored);
    }
}
