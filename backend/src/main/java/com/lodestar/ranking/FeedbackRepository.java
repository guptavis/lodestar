package com.lodestar.ranking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class FeedbackRepository {

    private final JdbcClient jdbc;

    public FeedbackRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void upsert(UUID userId, long articleId, String action) {
        jdbc.sql("""
                        insert into feedback (user_id, article_id, action)
                        values (:userId, :articleId, :action)
                        on conflict (user_id, article_id) do update set
                            action = excluded.action, updated_at = now()
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .param("action", action)
                .update();
    }

    public void remove(UUID userId, long articleId) {
        jdbc.sql("""
                        delete from feedback
                        where user_id = :userId and article_id = :articleId
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .update();
    }

    public boolean isInUserStream(UUID userId, long articleId) {
        Integer count = jdbc.sql("""
                        select count(*) from articles a
                        join subscriptions s on s.feed_id = a.feed_id and s.user_id = :userId
                        where a.id = :articleId
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .query(Integer.class)
                .single();
        return count != null && count > 0;
    }
}
