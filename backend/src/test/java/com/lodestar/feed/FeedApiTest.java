package com.lodestar.feed;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.auth.UserService;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FeedApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    JdbcTemplate ddl;

    @Autowired
    UserService users;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    @Autowired
    FeedService feedService;

    WireMockServer server;

    @BeforeEach
    void setUp() {
        server = new WireMockServer(options().dynamicPort());
        server.start();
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
        assertThat(pollJobCount()).isEqualTo(1);

        mvc.perform(get("/api/feeds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].feedUrl").value(server.baseUrl() + "/feed.xml"));
    }

    @Test
    void rejectsAUrlThatIsNotAFeed() throws Exception {
        server.stubFor(com.github.tomakehurst.wiremock.client.WireMock
                .get(urlEqualTo("/page")).willReturn(aResponse()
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
        assertThat(pollJobCount()).isEqualTo(1);

        Feed feed = feeds.findByUrl(server.baseUrl() + "/duplicate.xml").orElseThrow();
        String jobFeedId = jdbc.sql(
                        "select payload ->> 'feedId' from jobs where type = 'poll_feed'")
                .query(String.class)
                .single();
        assertThat(jobFeedId).isEqualTo(Long.toString(feed.id()));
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

    @Test
    void doesNotLeakFetchFailureDetails() throws Exception {
        MvcResult result = mvc.perform(post("/api/feeds")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"http://127.0.0.1:1/secret-feed\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Could not fetch feed URL"))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat(body).doesNotContain("127.0.0.1");
        assertThat(body).doesNotContain("Request failed");
        assertThat(body).doesNotContain("Could not resolve host");
        assertThat(body).doesNotContain("Blocked address");
    }

    @Test
    void enforcesTheFeedAdditionRateLimit() throws Exception {
        User user = newUser("rate-limit");
        stubFeed("/rate.xml");
        String body = "{\"url\":\"" + server.baseUrl() + "/rate.xml\"}";

        for (int attempt = 0; attempt < 10; attempt++) {
            mvc.perform(post("/api/feeds")
                            .with(csrf())
                            .with(authentication(tokenFor(user)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().is2xxSuccessful());
        }

        mvc.perform(post("/api/feeds")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Rate limit exceeded"));
    }

    @Test
    void cannotUnsubscribeAnotherUsersSubscription() throws Exception {
        User other = newUser("idor");
        long feedId = feeds.upsert(server.baseUrl() + "/idor.xml", null, "IDOR", null);
        subscriptions.subscribe(other.id(), feedId);

        mvc.perform(delete("/api/feeds/" + feedId + "/subscription").with(csrf()))
                .andExpect(status().isNotFound());

        assertThat(subscriptions.exists(other.id(), feedId)).isTrue();
        assertThat(feeds.findById(feedId)).isPresent();
    }

    @Test
    void doesNotReenqueuePollJobWhileOneIsRunning() throws Exception {
        User first = newUser("running-a");
        User second = newUser("running-b");
        stubFeed("/running.xml");
        String body = "{\"url\":\"" + server.baseUrl() + "/running.xml\"}";

        mvc.perform(post("/api/feeds").with(csrf())
                        .with(authentication(tokenFor(first)))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        jdbc.sql("update jobs set status = 'running' where type = 'poll_feed'").update();

        mvc.perform(post("/api/feeds").with(csrf())
                        .with(authentication(tokenFor(second)))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());

        assertThat(pollJobCount()).isEqualTo(1);
    }

    @Test
    void enqueuesOnlyOnePollJobWhenTwoUsersAddTheSameNewFeedConcurrently() throws Exception {
        User first = newUser("concurrent-a");
        User second = newUser("concurrent-b");
        stubFeed("/concurrent.xml");
        String url = server.baseUrl() + "/concurrent.xml";

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);
        try {
            Future<?> firstAdd = executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return feedService.add(first.id(), url);
            });
            Future<?> secondAdd = executor.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                return feedService.add(second.id(), url);
            });
            firstAdd.get(10, TimeUnit.SECONDS);
            secondAdd.get(10, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(subscriptions.feedIdsForUser(first.id())).hasSize(1);
        assertThat(subscriptions.feedIdsForUser(second.id())).hasSize(1);
        assertThat(pollJobCount()).isEqualTo(1);
    }

    @Test
    void rollsBackFeedWritesWhenThePollJobCannotBeEnqueued() throws Exception {
        stubFeed("/rollback.xml");
        String body = "{\"url\":\"" + server.baseUrl() + "/rollback.xml\"}";

        ddl.execute("alter table jobs rename to jobs_unavailable");
        try {
            mvc.perform(post("/api/feeds")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isInternalServerError());
        } finally {
            ddl.execute("alter table jobs_unavailable rename to jobs");
        }

        assertThat(feeds.findByUrl(server.baseUrl() + "/rollback.xml")).isEmpty();
        assertThat(subscriptions.feedIdsForUser(users.devUser().id())).isEmpty();
        assertThat(pollJobCount()).isZero();
    }

    private User newUser(String prefix) {
        String subject = prefix + "-" + UUID.randomUUID();
        return userRepository.upsert(UUID.randomUUID(), "dev", subject, null, null);
    }

    private Authentication tokenFor(User user) {
        return new UsernamePasswordAuthenticationToken(
                user, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private int pollJobCount() {
        Integer jobs = jdbc.sql("select count(*) from jobs where type = 'poll_feed'")
                .query(Integer.class)
                .single();
        return jobs == null ? 0 : jobs;
    }

    private void stubFeed(String path) {
        server.stubFor(com.github.tomakehurst.wiremock.client.WireMock
                .get(urlEqualTo(path)).willReturn(aResponse()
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
