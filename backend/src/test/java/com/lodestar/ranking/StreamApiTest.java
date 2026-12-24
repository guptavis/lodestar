package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class StreamApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserService users;

    User user;
    long firstFeed;
    long secondFeed;
    long top;
    long second;
    long third;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from article_reading").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("""
                update users set profile_version = 1, interest_profile = null,
                    profile_embedding = null, taste_vector = null
                where provider = 'dev'
                """).update();
        user = users.devUser();
        firstFeed = feed("https://stream.example/one");
        secondFeed = feed("https://stream.example/two");
        top = article(firstFeed, "Top", 1);
        second = article(secondFeed, "Second", 2);
        third = article(firstFeed, "Third", 3);
        score(top, 90, 1);
        score(second, 85, 1);
        score(third, 80, 1);
        long below = article(firstFeed, "Below", 4);
        score(below, 30, 1);
        long hidden = article(firstFeed, "Hidden", 5);
        score(hidden, 99, 1);
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'hide')")
                .param("u", user.id()).param("a", hidden).update();
        long oldVersion = article(firstFeed, "Old version", 6);
        score(oldVersion, 95, 0);
    }

    @Test
    void showsScoresFromPreviousProfileVersions() throws Exception {
        mvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4))
                .andExpect(jsonPath("$.items[0].title").value("Old version"))
                .andExpect(jsonPath("$.items[0].relevance").value(95))
                .andExpect(jsonPath("$.items[1].title").value("Top"))
                .andExpect(jsonPath("$.items[1].relevance").value(90))
                .andExpect(jsonPath("$.items[1].source").value("Feed https://stream.example/one"))
                .andExpect(jsonPath("$.items[2].title").value("Second"))
                .andExpect(jsonPath("$.items[3].title").value("Third"))
                .andExpect(jsonPath("$.hasMore").value(false));
    }

    @Test
    void doesNotLeakAnotherUsersScores() throws Exception {
        long leaky = article(firstFeed, "Leaky", 1);
        UUID otherId = UUID.randomUUID();
        jdbc.sql("insert into users (id, provider, provider_subject) values (:id, 'test', :subject)")
                .param("id", otherId).param("subject", otherId.toString()).update();
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, summary,
                            reason, model, profile_version)
                        values (:userId, :articleId, 100, 'Other. Two.', 'Other', 'deepseek-flash', 1)
                        """)
                .param("userId", otherId).param("articleId", leaky).update();

        mvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[?(@.title == 'Leaky')]").isEmpty());
    }

    @Test
    void excludesReadArticles() throws Exception {
        jdbc.sql("""
                        insert into article_reading (user_id, article_id)
                        values (:userId, :articleId)
                        """)
                .param("userId", user.id()).param("articleId", top).update();

        mvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].title").value("Old version"))
                .andExpect(jsonPath("$.items[1].title").value("Second"))
                .andExpect(jsonPath("$.items[2].title").value("Third"));
    }

    @Test
    void returnsTheUsersFeedbackOnEachItem() throws Exception {
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                .param("u", user.id()).param("a", top).update();

        mvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[1].title").value("Top"))
                .andExpect(jsonPath("$.items[1].feedback").value("like"))
                .andExpect(jsonPath("$.items[0].feedback").value(
                        org.hamcrest.Matchers.nullValue()));
    }

    @Test
    void appliesMinScoreFeedAndDateFilters() throws Exception {
        mvc.perform(get("/api/items").param("minScore", "85"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3));
        mvc.perform(get("/api/items").param("feedId", Long.toString(firstFeed)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].title").value("Old version"));
        mvc.perform(get("/api/items")
                        .param("since", Instant.now().minus(150, ChronoUnit.MINUTES).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2));
    }

    @Test
    void paginates() throws Exception {
        mvc.perform(get("/api/items").param("page", "0").param("size", "1"))
                .andExpect(jsonPath("$.items[0].title").value("Old version"))
                .andExpect(jsonPath("$.hasMore").value(true));
        mvc.perform(get("/api/items").param("page", "1").param("size", "1"))
                .andExpect(jsonPath("$.items[0].title").value("Top"))
                .andExpect(jsonPath("$.hasMore").value(true));
    }

    @Test
    void rejectsInvalidPageSizes() throws Exception {
        mvc.perform(get("/api/items").param("size", "100"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void returns405ProblemJsonForUnsupportedMethod() throws Exception {
        mvc.perform(post("/api/items").with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void returns415ProblemJsonForUnsupportedMediaType() throws Exception {
        mvc.perform(post("/api/feeds").with(csrf())
                        .contentType("text/plain")
                        .content("not json"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(415));
    }

    private long feed(String url) {
        return jdbc.sql("insert into feeds (feed_url, title) values (:url, :title) returning id")
                .param("url", url).param("title", "Feed " + url)
                .query(Long.class).single();
    }

    private long article(long feedId, String title, int hoursAgo) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, link, published_at)
                        values (:feedId, :guid, :title, :link, :publishedAt)
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", title + feedId)
                .param("title", title)
                .param("link", "https://stream.example/" + title)
                .param("publishedAt", Timestamp.from(Instant.now().minus(hoursAgo, ChronoUnit.HOURS)))
                .query(Long.class).single();
    }

    private void score(long articleId, int relevance, int profileVersion) {
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, summary,
                            reason, model, profile_version)
                        values (:userId, :articleId, :relevance, 'Summary. Two.',
                            'Reason', 'deepseek-flash', :version)
                        """)
                .param("userId", user.id())
                .param("articleId", articleId)
                .param("relevance", relevance)
                .param("version", profileVersion)
                .update();
    }
}
