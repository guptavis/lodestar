package com.lodestar.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.session.SessionProperties;
import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.Collection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SecurityConfigTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES =
            new PostgreSQLContainer<>("pgvector/pgvector:pg16");

    @Autowired
    MockMvc mvc;

    @Autowired
    @Qualifier("lodestarOidcUserService")
    OAuth2UserService<OidcUserRequest, OidcUser> oidcUserService;

    @Autowired
    ClientRegistrationRepository clientRegistrationRepository;

    @Autowired
    SessionProperties sessionProperties;

    @Autowired
    ServerProperties serverProperties;

    @Test
    void productionOidcChainWiresWithoutDevProfile() throws Exception {
        assertThat(oidcUserService).isNotNull();
        mvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void googleRegistrationResolvesWithProviderMetadata() {
        ClientRegistration google = clientRegistrationRepository.findByRegistrationId("google");
        assertThat(google).isNotNull();
        assertThat(google.getProviderDetails().getAuthorizationUri()).isNotNull();
    }

    @Test
    void keepsSessionsActiveForSevenWeeks() throws Exception {
        assertThat(sessionProperties.getTimeout()).isEqualTo(Duration.ofDays(49));
        assertThat(serverProperties.getServlet().getSession().getCookie().getMaxAge())
                .isEqualTo(Duration.ofDays(49));

        MvcResult result = mvc.perform(get("/oauth2/authorization/google"))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        Collection<String> cookies = result.getResponse().getHeaders("Set-Cookie");
        assertThat(cookies)
                .anySatisfy(cookie -> {
                    assertThat(cookie).startsWith("SESSION=");
                    assertThat(cookie).contains("Max-Age=4233600");
                });
    }
}
