package com.lodestar.popular;

import com.lodestar.auth.User;
import com.lodestar.auth.UserService;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PopularApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserService users;

    @MockitoBean
    HackerNewsService service;

    @BeforeEach
    void clean() {
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
    }

    @Test
    void returnsPopularItems() throws Exception {
        when(service.popular()).thenReturn(List.of(
                new PopularItem(100L, "A great article", "https://example.com/post",
                        120, 45, "example.com", Instant.ofEpochSecond(1600000000))));

        mvc.perform(get("/api/popular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].articleId").value(100))
                .andExpect(jsonPath("$[0].title").value("A great article"))
                .andExpect(jsonPath("$[0].score").value(120))
                .andExpect(jsonPath("$[0].comments").value(45))
                .andExpect(jsonPath("$[0].domain").value("example.com"));
    }

    @Test
    void excludesStoriesHiddenOrDislikedByCurrentUser() throws Exception {
        User user = users.devUser();
        long feedId = jdbc.sql("""
                        insert into feeds (feed_url, title)
                        values ('https://news.ycombinator.com/rss', 'Hacker News')
                        returning id
                        """)
                .query(Long.class)
                .single();
        long hidden = article(feedId, "hn-best-1");
        long disliked = article(feedId, "hn-best-2");
        long visible = article(feedId, "hn-best-3");
        feedback(user, hidden, "hide");
        feedback(user, disliked, "dislike");
        when(service.popular()).thenReturn(List.of(
                item(hidden, "Hidden article"),
                item(disliked, "Disliked article"),
                item(visible, "Visible article")));

        mvc.perform(get("/api/popular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].articleId").value(visible))
                .andExpect(jsonPath("$[0].title").value("Visible article"));
    }

    private long article(long feedId, String guid) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, link)
                        values (:feedId, :guid, :guid, :link)
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", guid)
                .param("link", "https://example.com/" + guid)
                .query(Long.class)
                .single();
    }

    private void feedback(User user, long articleId, String action) {
        jdbc.sql("""
                        insert into feedback (user_id, article_id, action)
                        values (:userId, :articleId, :action)
                        """)
                .param("userId", user.id())
                .param("articleId", articleId)
                .param("action", action)
                .update();
    }

    private PopularItem item(long articleId, String title) {
        return new PopularItem(articleId, title, "https://example.com/" + articleId,
                120, 45, "example.com", Instant.ofEpochSecond(1600000000));
    }
}
