package com.lodestar.schedule;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RetentionServiceTest extends PostgresTestBase {

    @Autowired
    RetentionService retention;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_scores").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
        jdbc.sql("delete from users where provider = 'test'").update();
    }

    @Test
    void removesOldArticlesAndOldFinishedJobsButKeepsPendingWork() {
        UUID userId = UUID.randomUUID();
        jdbc.sql("""
                        insert into users (id, provider, provider_subject)
                        values (:id, 'test', :subject)
                        """)
                .param("id", userId).param("subject", userId.toString()).update();
        long feedId = jdbc.sql("""
                        insert into feeds (feed_url, title) values ('https://retention.example/feed', 'R')
                        returning id
                        """)
                .query(Long.class).single();
        long oldArticle = article(feedId, "old", "now() - interval '100 days'");
        long newArticle = article(feedId, "new", "now()");
        jdbc.sql("""
                        insert into article_scores (user_id, article_id, relevance, profile_version)
                        values (:userId, :articleId, 50, 1)
                        """)
                .param("userId", userId).param("articleId", oldArticle).update();
        jdbc.sql("""
                        insert into feedback (user_id, article_id, action)
                        values (:userId, :articleId, 'like')
                        """)
                .param("userId", userId).param("articleId", oldArticle).update();
        long oldDone = job("done", "now() - interval '8 days'");
        long oldFailed = job("failed", "now() - interval '8 days'");
        long oldPending = job("pending", "now() - interval '8 days'");

        RetentionService.RetentionResult result = retention.purge();

        assertThat(result.articlesDeleted()).isGreaterThanOrEqualTo(1);
        assertThat(result.jobsDeleted()).isGreaterThanOrEqualTo(2);
        assertThat(count("articles", oldArticle)).isZero();
        assertThat(count("articles", newArticle)).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from article_scores where article_id = :id")
                .param("id", oldArticle).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("select count(*) from feedback where article_id = :id")
                .param("id", oldArticle).query(Integer.class).single()).isZero();
        assertThat(count("jobs", oldDone)).isZero();
        assertThat(count("jobs", oldFailed)).isZero();
        assertThat(count("jobs", oldPending)).isEqualTo(1);
    }

    private long article(long feedId, String guid, String publishedAtExpression) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, published_at)
                        values (:feedId, :guid, :guid, %s)
                        returning id
                        """.formatted(publishedAtExpression))
                .param("feedId", feedId).param("guid", guid)
                .query(Long.class).single();
    }

    private long job(String status, String createdAtExpression) {
        return jdbc.sql("""
                        insert into jobs (type, payload, status, created_at)
                        values ('retention-test', '{}'::jsonb, :status, %s)
                        returning id
                        """.formatted(createdAtExpression))
                .param("status", status)
                .query(Long.class).single();
    }

    private int count(String table, long id) {
        return jdbc.sql("select count(*) from " + table + " where id = :id")
                .param("id", id)
                .query(Integer.class)
                .single();
    }
}
