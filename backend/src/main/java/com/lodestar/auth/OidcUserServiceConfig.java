package com.lodestar.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

@Configuration
@Profile("!dev")
public class OidcUserServiceConfig {

    @Bean
    OAuth2UserService<OidcUserRequest, OidcUser> lodestarOidcUserService(UserService users) {
        OidcUserService delegate = new OidcUserService();
        return request -> {
            OidcUser oidcUser = delegate.loadUser(request);
            users.upsertOidc(oidcUser.getSubject(), oidcUser.getEmail(), oidcUser.getFullName());
            return oidcUser;
        };
    }
}
