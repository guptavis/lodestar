package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class FeedbackApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserRepository userRepository;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    User user;
    long feedId;
    long articleId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        user = userRepository.upsert(UUID.randomUUID(), "dev",
                "feedback-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://feedback.example/feed.xml", null, "Feedback Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, link)
                        values (:feedId, 'feedback-1', 'Feedback article',
                            'https://feedback.example/1')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
    }

    @Test
    void likesAnArticleAndEnqueuesJobs() throws Exception {
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction()).isEqualTo("like");
        assertThat(jobTypes()).contains("recompute_taste", "score_user_articles");
        assertThat(jobTypes()).doesNotContain("extract_interest_terms", "synthesize_interest_themes");
        assertThat(rankingVersion()).isEqualTo(2);
    }

    @Test
    void hidesAnArticle() throws Exception {
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"hide\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction()).isEqualTo("hide");
        assertThat(jobTypes()).doesNotContain("extract_interest_terms", "synthesize_interest_themes");
    }

    @Test
    void dislikesAnArticle() throws Exception {
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"dislike\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction()).isEqualTo("dislike");
    }

    @Test
    void noneRemovesExistingFeedback() throws Exception {
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                .param("u", user.id()).param("a", articleId).update();

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"none\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction()).isNull();
    }

    @Test
    void rejectsAnInvalidAction() throws Exception {
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"meh\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("action must be one of like, dislike, hide, none"));
    }

    @Test
    void rejectsFeedbackForAnArticleTheUserDoesNotSubscribeTo() throws Exception {
        User other = userRepository.upsert(UUID.randomUUID(), "dev",
                "feedback-other-" + UUID.randomUUID(), null, null);

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void allowsFeedbackOnHackerNewsStoriesWithoutSubscription() throws Exception {
        long hnFeedId = feeds.upsert("https://news.ycombinator.com/rss", null, "Hacker News", null);
        long hnArticleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, link)
                        values (:feedId, 'hn-best-1', 'HN story', 'https://example.com/hn')
                        returning id
                        """)
                .param("feedId", hnFeedId)
                .query(Long.class)
                .single();

        mvc.perform(post("/api/items/" + hnArticleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"hide\"}"))
                .andExpect(status().isNoContent());

        assertThat(feedbackAction(hnArticleId)).isEqualTo("hide");
    }

    @Test
    void enforcesTheFeedbackRateLimit() throws Exception {
        for (int attempt = 0; attempt < 60; attempt++) {
            mvc.perform(post("/api/items/" + articleId + "/feedback")
                            .with(csrf())
                            .with(authentication(tokenFor(user)))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"action\":\"like\"}"))
                    .andExpect(status().isNoContent());
        }

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf())
                        .with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.detail").value("Rate limit exceeded"));
    }

    @Test
    void enqueuesThemeSynthesisAfterTwentySignals() throws Exception {
        for (int i = 0; i < 19; i++) {
            long extra = insertArticle("feedback-extra-" + i);
            jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                    .param("u", user.id()).param("a", extra).update();
        }

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());

        assertThat(jobTypes()).contains("synthesize_interest_themes");
    }

    private long insertArticle(String guid) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title)
                        values (:feedId, :guid, :guid)
                        returning id
                        """)
                .param("feedId", feedId).param("guid", guid)
                .query(Long.class).single();
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private String feedbackAction() {
        return feedbackAction(articleId);
    }

    private String feedbackAction(long article) {
        return jdbc.sql("select action from feedback where user_id = :u and article_id = :a")
                .param("u", user.id()).param("a", article)
                .query(String.class).list().stream().findFirst().orElse(null);
    }

    private List<String> jobTypes() {
        return jdbc.sql("select type from jobs order by type").query(String.class).list();
    }

    private int rankingVersion() {
        return jdbc.sql("select ranking_version from users where id = :id")
                .param("id", user.id())
                .query(Integer.class)
                .single();
    }
}
