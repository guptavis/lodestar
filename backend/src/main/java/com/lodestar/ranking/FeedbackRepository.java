package com.lodestar.ranking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class FeedbackRepository {

    private final JdbcClient jdbc;

    public FeedbackRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<String> recentTitles(UUID userId, String action, int limit) {
        return jdbc.sql("""
                        select a.title from feedback fb
                        join articles a on a.id = fb.article_id
                        where fb.user_id = :userId and fb.action = :action
                        order by fb.updated_at desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("action", action)
                .param("limit", limit)
                .query(String.class)
                .list();
    }
}
