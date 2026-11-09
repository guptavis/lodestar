package com.lodestar.feed;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.configureFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FeedApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserService users;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
        configureFor(server.port());
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
    }

    @AfterEach
    void tearDown() {
        server.stop();
    }

    @Test
    void addsAValidatedFeedAndSubscription() throws Exception {
        stubFeed("/feed.xml");

        mvc.perform(post("/api/feeds")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + server.baseUrl() + "/feed.xml\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Test Feed"))
                .andExpect(jsonPath("$.consecutiveFailures").value(0))
                .andExpect(jsonPath("$.failing").value(false));

        assertThat(feeds.findByUrl(server.baseUrl() + "/feed.xml")).isPresent();
        assertThat(subscriptions.feedIdsForUser(users.devUser().id())).hasSize(1);
        Integer jobs = jdbc.sql("select count(*) from jobs where type = 'poll_feed'")
                .query(Integer.class)
                .single();
        assertThat(jobs).isEqualTo(1);

        mvc.perform(get("/api/feeds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].feedUrl").value(server.baseUrl() + "/feed.xml"));
    }

    @Test
    void rejectsAUrlThatIsNotAFeed() throws Exception {
        stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo("/page")).willReturn(aResponse()
                .withHeader("Content-Type", "text/html")
                .withBody("<html><body>not a feed</body></html>")));

        mvc.perform(post("/api/feeds")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"" + server.baseUrl() + "/page\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("URL is not a valid RSS or Atom feed"));

        assertThat(feeds.findByUrl(server.baseUrl() + "/page")).isEmpty();
    }

    @Test
    void addingTheSameFeedTwiceIsIdempotent() throws Exception {
        stubFeed("/duplicate.xml");
        String body = "{\"url\":\"" + server.baseUrl() + "/duplicate.xml\"}";

        mvc.perform(post("/api/feeds").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/feeds").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());

        assertThat(subscriptions.feedIdsForUser(users.devUser().id())).hasSize(1);
        Integer jobs = jdbc.sql("select count(*) from jobs where type = 'poll_feed'")
                .query(Integer.class)
                .single();
        assertThat(jobs).isEqualTo(1);
    }

    @Test
    void unsubscribesWithoutDeletingTheSharedFeed() throws Exception {
        User user = users.devUser();
        long feedId = feeds.upsert(server.baseUrl() + "/seed.xml", null, "Seed", null);
        subscriptions.subscribe(user.id(), feedId);

        mvc.perform(delete("/api/feeds/" + feedId + "/subscription").with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(subscriptions.exists(user.id(), feedId)).isFalse();
        assertThat(feeds.findById(feedId)).isPresent();
    }

    private void stubFeed(String path) {
        stubFor(com.github.tomakehurst.wiremock.client.WireMock.get(urlEqualTo(path)).willReturn(aResponse()
                .withHeader("Content-Type", "application/rss+xml")
                .withHeader("ETag", "\"feed-v1\"")
                .withBody("""
                        <?xml version="1.0" encoding="UTF-8"?>
                        <rss version="2.0">
                          <channel>
                            <title>Test Feed</title>
                            <link>https://test.example/</link>
                            <description>A test feed</description>
                            <item>
                              <title>One item</title>
                              <link>https://test.example/1</link>
                              <guid>test-1</guid>
                            </item>
                          </channel>
                        </rss>
                        """)));
    }
}
