package com.lodestar.schedule;

import com.lodestar.common.VectorUtils;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DispatcherTest extends PostgresTestBase {

    @Autowired
    ScoreDispatcher dispatcher;

    @Autowired
    JdbcClient jdbc;

    UUID userId;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();

        userId = UUID.randomUUID();
        jdbc.sql("""
                        insert into users (id, provider, provider_subject, interest_profile,
                            profile_version, profile_embedding, taste_vector)
                        values (:id, 'test', :subject, 'an interest profile for testing',
                            1, cast(:vector as vector), cast(:vector as vector))
                        """)
                .param("id", userId)
                .param("subject", userId.toString())
                .param("vector", VectorUtils.toSql(new float[768]))
                .update();
        long feedId = jdbc.sql("""
                        insert into feeds (feed_url, title) values ('https://dispatch.example/feed', 'D')
                        returning id
                        """)
                .query(Long.class).single();
        jdbc.sql("""
                        insert into articles (feed_id, guid, title, published_at, embedding)
                        values (:feedId, 'a1', 'Article', now(), cast(:vector as vector))
                        """)
                .param("feedId", feedId)
                .param("vector", VectorUtils.toSql(vector()))
                .update();
        jdbc.sql("insert into subscriptions (user_id, feed_id) values (:userId, :feedId)")
                .param("userId", userId).param("feedId", feedId).update();
    }

    @Test
    void enqueuesOneScoreJobPerUserWithoutDuplicates() {
        assertThat(dispatcher.dispatch()).isEqualTo(1);
        assertThat(dispatcher.dispatch()).isZero();

        Integer jobs = jdbc.sql("""
                        select count(*) from jobs
                        where type = 'score_user_articles'
                            and payload ->> 'userId' = :userId
                        """)
                .param("userId", userId.toString())
                .query(Integer.class).single();
        assertThat(jobs).isEqualTo(1);
    }

    @Test
    void doesNotReenqueueWhileScoreJobIsRunning() {
        assertThat(dispatcher.dispatch()).isEqualTo(1);
        jdbc.sql("""
                        update jobs set status = 'running'
                        where type = 'score_user_articles'
                            and payload ->> 'userId' = :userId
                        """)
                .param("userId", userId.toString())
                .update();

        assertThat(dispatcher.dispatch()).isZero();

        Integer jobs = jdbc.sql("""
                        select count(*) from jobs
                        where type = 'score_user_articles'
                            and payload ->> 'userId' = :userId
                        """)
                .param("userId", userId.toString())
                .query(Integer.class).single();
        assertThat(jobs).isEqualTo(1);
    }

    private float[] vector() {
        float[] vector = new float[768];
        vector[0] = 1f;
        return vector;
    }
}
