package com.lodestar.ranking;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.FakeChatClient;
import com.lodestar.support.FakeChatConfig;
import com.lodestar.support.PostgresTestBase;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeChatConfig.class)
class SummaryApiTest extends PostgresTestBase {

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

    User user;
    long feedId;
    long articleId;

    @BeforeEach
    void setUp() {
        chat.reset();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        user = userRepository.upsert(UUID.randomUUID(), "dev", "summary-" + UUID.randomUUID(), null, null);
        feedId = feeds.upsert("https://summary.example/feed.xml", null, "Summary Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        articleId = jdbc.sql("""
                        insert into articles (feed_id, guid, title, content)
                        values (:feedId, 'summary-1', 'A long article',
                            'This article explains something in depth.')
                        returning id
                        """)
                .param("feedId", feedId)
                .query(Long.class)
                .single();
    }

    @Test
    void generatesAndCachesASummary() throws Exception {
        chat.enqueue("{\"summary\":\"Intro paragraph.\\n- point one\\n- point two\"}");

        mvc.perform(post("/api/items/" + articleId + "/summary")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.articleId").value(articleId))
                .andExpect(jsonPath("$.summary").value(containsString("point one")));

        mvc.perform(post("/api/items/" + articleId + "/summary")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary").value(containsString("point one")));

        assertThat(chat.prompts()).hasSize(1);
    }

    @Test
    void rejectsArticleOutsideTheUsersStream() throws Exception {
        User other = userRepository.upsert(UUID.randomUUID(), "dev",
                "summary-other-" + UUID.randomUUID(), null, null);

        mvc.perform(post("/api/items/" + articleId + "/summary")
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isNotFound());
    }

    private Authentication tokenFor(User value) {
        return new UsernamePasswordAuthenticationToken(
                value, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
