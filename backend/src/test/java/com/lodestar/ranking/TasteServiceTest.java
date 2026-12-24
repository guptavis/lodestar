package com.lodestar.ranking;

import com.lodestar.common.VectorUtils;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TasteServiceTest extends PostgresTestBase {

    @Autowired
    TasteService tastes;

    @Autowired
    JdbcClient jdbc;

    UUID userId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();

        userId = UUID.randomUUID();
        jdbc.sql("""
                        insert into users (id, provider, provider_subject,
                            profile_embedding, taste_vector)
                        values (:id, 'test', :subject,
                            cast(:vector as vector), cast(:vector as vector))
                        """)
                .param("id", userId)
                .param("subject", userId.toString())
                .param("vector", VectorUtils.toSql(vector(0)))
                .update();
    }

    @Test
    void usesTheProfileWhenThereIsNoFeedback() {
        tastes.recompute(userId);

        assertThat(readTaste()[0]).isCloseTo(1f, within(0.0001f));
    }

    @Test
    void blendsLikesAndDislikesIntoTheTasteVector() {
        long feedId = jdbc.sql("""
                        insert into feeds (feed_url, title) values ('https://taste.example/feed', 'Taste')
                        returning id
                        """)
                .query(Long.class).single();
        long liked = article(feedId, "liked", vector(0));
        long disliked = article(feedId, "disliked", vector(1));
        jdbc.sql("""
                        insert into feedback (user_id, article_id, action)
                        values (:userId, :liked, 'like'), (:userId, :disliked, 'dislike')
                        """)
                .param("userId", userId)
                .param("liked", liked)
                .param("disliked", disliked)
                .update();

        tastes.recompute(userId);

        float[] taste = readTaste();
        assertThat(taste[0]).isGreaterThan(0.9f);
        assertThat(taste[1]).isLessThan(-0.2f);
    }

    @Test
    void weighsRecentFeedbackMoreStronglyThanOldFeedback() {
        jdbc.sql("""
                        update users set profile_embedding = cast(:profile as vector),
                            taste_vector = cast(:profile as vector)
                        where id = :id
                        """)
                .param("profile", VectorUtils.toSql(vector(2)))
                .param("id", userId)
                .update();
        long feedId = jdbc.sql("""
                        insert into feeds (feed_url, title) values ('https://taste.example/recency', 'Recency')
                        returning id
                        """)
                .query(Long.class).single();
        long old = article(feedId, "old", vector(0));
        long recent = article(feedId, "recent", vector(1));
        jdbc.sql("""
                        insert into feedback (user_id, article_id, action, updated_at)
                        values (:userId, :old, 'like', :oldAt), (:userId, :recent, 'like', :recentAt)
                        """)
                .param("userId", userId)
                .param("old", old)
                .param("recent", recent)
                .param("oldAt", Timestamp.from(Instant.now().minus(90, ChronoUnit.DAYS)))
                .param("recentAt", Timestamp.from(Instant.now()))
                .update();

        tastes.recompute(userId);

        float[] taste = readTaste();
        assertThat(taste[1]).isGreaterThan(0.35f);
        assertThat(taste[0]).isLessThan(0.02f);
    }

    private long article(long feedId, String guid, float[] embedding) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, embedding)
                        values (:feedId, :guid, :guid, cast(:embedding as vector))
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", guid)
                .param("embedding", VectorUtils.toSql(embedding))
                .query(Long.class)
                .single();
    }

    private float[] readTaste() {
        String value = jdbc.sql("select taste_vector::text from users where id = :id")
                .param("id", userId)
                .query(String.class)
                .single();
        return VectorUtils.parse(value);
    }

    private float[] vector(int oneAt) {
        float[] vector = new float[768];
        vector[oneAt] = 1f;
        return vector;
    }
}
