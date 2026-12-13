package com.lodestar.discovery;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.FakeChatClient;
import com.lodestar.support.FakeChatConfig;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeChatConfig.class)
class DiscoveryApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    FakeChatClient chat;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        chat.reset();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from feeds").update();
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void returnsValidatedCandidatesWithSampleTitles() throws Exception {
        stubFeed("/feed.xml", "Recommended Feed");
        chat.enqueue("""
                {"feeds":[{"title":"Recommended Feed","feed_url":"%s/feed.xml",
                  "site_url":"%s","reason":"Matches distributed systems"}]}
                """.formatted(server.baseUrl(), server.baseUrl()));
        User user = newOnboardedUser("valid");

        mvc.perform(post("/api/discovery").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].valid").value(true))
                .andExpect(jsonPath("$[0].title").value("Recommended Feed"))
                .andExpect(jsonPath("$[0].feedUrl").value(server.baseUrl() + "/feed.xml"))
                .andExpect(jsonPath("$[0].reason").value("Matches distributed systems"))
                .andExpect(jsonPath("$[0].sampleTitles[0]").value("First item"))
                .andExpect(jsonPath("$[0].sampleTitles[1]").value("Second item"));
    }

    @Test
    void filtersAlreadySubscribedFeeds() throws Exception {
        User user = newOnboardedUser("subscribed");
        long feedId = feeds.upsert(server.baseUrl() + "/feed.xml", null, "Already Have", null);
        subscriptions.subscribe(user.id(), feedId);
        chat.enqueue("""
                {"feeds":[{"title":"Already Have","feed_url":"%s/feed.xml","reason":"dup"}]}
                """.formatted(server.baseUrl()));

        mvc.perform(post("/api/discovery").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void marksUnparsableFeedsInvalid() throws Exception {
        server.stubFor(get(urlEqualTo("/page")).willReturn(aResponse()
                .withHeader("Content-Type", "text/html")
                .withBody("<html><body>not a feed</body></html>")));
        chat.enqueue("""
                {"feeds":[{"title":"Broken","feed_url":"%s/page","reason":"looks relevant"}]}
                """.formatted(server.baseUrl()));
        User user = newOnboardedUser("broken");

        mvc.perform(post("/api/discovery").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].valid").value(false))
                .andExpect(jsonPath("$[0].error").value("Could not fetch or parse this feed"))
                .andExpect(jsonPath("$[0].sampleTitles").isEmpty());
    }

    @Test
    void rejectsUsersWhoHaveNotOnboarded() throws Exception {
        User user = userRepository.upsert(UUID.randomUUID(), "dev",
                "not-onboarded-" + UUID.randomUUID(), null, null);

        mvc.perform(post("/api/discovery").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void enforcesTheDiscoveryRateLimit() throws Exception {
        stubFeed("/feed.xml", "Recommended Feed");
        chat.enqueue("""
                {"feeds":[{"title":"Recommended Feed","feed_url":"%s/feed.xml","reason":"ok"}]}
                """.formatted(server.baseUrl()));
        User user = newOnboardedUser("rate-limit");

        mvc.perform(post("/api/discovery").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk());

        mvc.perform(post("/api/discovery").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Rate limit exceeded"));
    }

    @Test
    void limitsToTenCandidates() throws Exception {
        StringBuilder feeds = new StringBuilder("[");
        for (int i = 0; i < 12; i++) {
            if (i < 10) {
                stubFeed("/feed" + i + ".xml", "Feed " + i);
            }
            if (i > 0) {
                feeds.append(',');
            }
            feeds.append("{\"title\":\"Feed ").append(i)
                    .append("\",\"feed_url\":\"").append(server.baseUrl())
                    .append("/feed").append(i).append(".xml")
                    .append("\",\"reason\":\"ok\"}");
        }
        feeds.append(']');
        chat.enqueue("{\"feeds\":" + feeds + "}");
        User user = newOnboardedUser("cap");

        mvc.perform(post("/api/discovery").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(10));
    }

    private User newOnboardedUser(String prefix) {
        String subject = prefix + "-" + UUID.randomUUID();
        User user = userRepository.upsert(UUID.randomUUID(), "dev", subject, null, null);
        jdbc.sql("update users set interest_profile = 'distributed systems and Java' where id = :id")
                .param("id", user.id())
                .update();
        return user;
    }

    private Authentication tokenFor(User user) {
        return new UsernamePasswordAuthenticationToken(
                user, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private void stubFeed(String path, String title) {
        server.stubFor(get(urlEqualTo(path)).willReturn(aResponse()
                .withHeader("Content-Type", "application/rss+xml")
                .withBody("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <rss version="2.0">
                          <channel>
                            <title>%s</title>
                            <link>https://test.example/</link>
                            <description>A test feed</description>
                            <item>
                              <title>First item</title>
                              <link>https://test.example/1</link>
                              <guid>t1</guid>
                            </item>
                            <item>
                              <title>Second item</title>
                              <link>https://test.example/2</link>
                              <guid>t2</guid>
                            </item>
                          </channel>
                        </rss>
                        """.formatted(title))));
    }
}
