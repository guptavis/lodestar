package com.lodestar.ranking;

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

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Import(FakeChatConfig.class)
class InterestThemeServiceTest extends PostgresTestBase {

    @Autowired
    InterestThemeService service;

    @Autowired
    FakeChatClient chat;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    UUID userId;

    @BeforeEach
    void setUp() {
        chat.reset();
        jdbc.sql("delete from user_interest_themes").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();
        userId = UUID.randomUUID();
        users.upsert(userId, "dev", "theme-" + userId, null, null);
        long feedId = feeds.upsert("https://theme.example/feed.xml", null, "Theme Feed", null);
        subscriptions.subscribe(userId, feedId);
        long liked = article(feedId, "liked-1", "B-tree vs LSM tree storage engines", "Database internals deep dive.");
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like')")
                .param("u", userId).param("a", liked).update();
    }

    @Test
    void synthesizesAndPersistsThemes() {
        chat.enqueue("{\"liked_themes\":[\"database storage engines\"],\"disliked_themes\":[\"crypto\"]}");

        service.synthesize(userId);

        var themes = jdbc.sql("select liked_themes, disliked_themes from user_interest_themes where user_id = :u")
                .param("u", userId)
                .query((rs, rowNum) -> new String[]{
                        rs.getString("liked_themes"), rs.getString("disliked_themes")})
                .single();
        assertThat(themes[0]).contains("database storage engines");
        assertThat(themes[1]).contains("crypto");
    }

    @Test
    void ignoresInvalidChatOutput() {
        chat.enqueue("not json");

        service.synthesize(userId);

        assertThat(jdbc.sql("select count(*) from user_interest_themes where user_id = :u")
                .param("u", userId).query(Integer.class).single()).isZero();
    }

    private long article(long feedId, String guid, String title, String summary) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, summary)
                        values (:feedId, :guid, :title, :summary)
                        returning id
                        """)
                .param("feedId", feedId).param("guid", guid)
                .param("title", title).param("summary", summary)
                .query(Long.class).single();
    }
}
