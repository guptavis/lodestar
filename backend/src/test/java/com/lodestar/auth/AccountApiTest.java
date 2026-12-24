package com.lodestar.auth;

import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AccountApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    User user;
    long feedId;
    long articleId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from user_memories").update();
        jdbc.sql("delete from user_memory_settings").update();
        jdbc.sql("delete from user_memory_state").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        user = users.upsert(UUID.randomUUID(), "dev", "delete-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://delete.example/feed.xml", null, "Delete Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, link)
                        values (:feedId, 'delete-1', 'Shared article',
                            'https://delete.example/1')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, summary,
                            reason, model, profile_version)
                        values (:u, :a, 80, 'Summary. Two.', 'Reason', 'deepseek-flash', 1)
                        """)
                .param("u", user.id()).param("a", articleId).update();
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                .param("u", user.id()).param("a", articleId).update();
        jdbc.sql("""
                        insert into user_memories (user_id, category, content, source)
                        values (:u, 'preference', 'Prefers concise explanations', 'manual')
                        """)
                .param("u", user.id()).update();
        jdbc.sql("insert into user_memory_settings (user_id) values (:u)")
                .param("u", user.id()).update();
        jdbc.sql("insert into user_memory_state (user_id, dirty) values (:u, true)")
                .param("u", user.id()).update();
    }

    @Test
    void deletesTheAccountAndCascadesWhileKeepingSharedContent() throws Exception {
        mvc.perform(delete("/api/me").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());

        assertThat(users.findById(user.id())).isEmpty();
        assertThat(jdbc.sql("select count(*) from subscriptions where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from article_scores where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from feedback where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from user_memories where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from user_memory_settings where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from user_memory_state where user_id = :u")
                .param("u", user.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from articles where id = :a")
                .param("a", articleId).query(Integer.class).single()).isEqualTo(1);
        assertThat(feeds.findById(feedId)).isPresent();
    }

    @Test
    void deletedAccountCannotAuthenticate() throws Exception {
        mvc.perform(delete("/api/me").with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/me").with(authentication(tokenFor(user))))
                .andExpect(status().isUnauthorized());
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
