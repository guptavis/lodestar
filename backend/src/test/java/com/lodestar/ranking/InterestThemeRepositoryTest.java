package com.lodestar.ranking;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InterestThemeRepositoryTest extends PostgresTestBase {

    @Autowired
    InterestThemeRepository themes;

    @Autowired
    JdbcClient jdbc;

    UUID userId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from user_interest_themes").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();
        userId = UUID.randomUUID();
        jdbc.sql("insert into users (id, provider, provider_subject) values (:id, 'test', :subject)")
                .param("id", userId).param("subject", userId.toString()).update();
    }

    @Test
    void roundTripsThemes() {
        themes.upsertThemes(userId, List.of("database internals", "distributed systems"),
                List.of("crypto"), 21);

        var found = themes.findThemes(userId).orElseThrow();
        assertThat(found.liked()).containsExactly("database internals", "distributed systems");
        assertThat(found.disliked()).containsExactly("crypto");
        assertThat(found.feedbackCount()).isEqualTo(21);
    }

    @Test
    void returnsEmptyWhenNoThemesExist() {
        assertThat(themes.findThemes(userId)).isEmpty();
    }

    @Test
    void countsOnlyLikesAndDislikes() {
        long feedId = jdbc.sql("insert into feeds (feed_url, title) values ('https://x.example/feed', 'X') returning id")
                .query(Long.class).single();
        long a = article(feedId, "a");
        long b = article(feedId, "b");
        long c = article(feedId, "c");
        jdbc.sql("insert into feedback (user_id, article_id, action) values (:u, :a, 'like'), (:u, :b, 'dislike'), (:u, :c, 'hide')")
                .param("u", userId).param("a", a).param("b", b).param("c", c).update();

        assertThat(themes.countFeedback(userId)).isEqualTo(2);
    }

    private long article(long feedId, String guid) {
        return jdbc.sql("insert into articles (feed_id, guid, title) values (:feedId, :guid, :guid) returning id")
                .param("feedId", feedId).param("guid", guid)
                .query(Long.class).single();
    }
}
