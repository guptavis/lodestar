package com.lodestar.ranking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class InterestRepository {

    private final JdbcClient jdbc;

    public InterestRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void applyDelta(UUID userId, String term, double delta) {
        jdbc.sql("""
                        insert into user_interests (user_id, term, weight)
                        values (:userId, :term, :delta)
                        on conflict (user_id, term) do update set
                            weight = user_interests.weight + :delta, updated_at = now()
                        """)
                .param("userId", userId)
                .param("term", term)
                .param("delta", delta)
                .update();
    }

    public List<String> topLiked(UUID userId, int limit) {
        return jdbc.sql("""
                        select term from user_interests
                        where user_id = :userId and weight > 0
                        order by weight desc, term
                        limit :limit
                        """)
                .param("userId", userId)
                .param("limit", limit)
                .query(String.class)
                .list();
    }

    public List<String> topDisliked(UUID userId, int limit) {
        return jdbc.sql("""
                        select term from user_interests
                        where user_id = :userId and weight < 0
                        order by weight asc, term
                        limit :limit
                        """)
                .param("userId", userId)
                .param("limit", limit)
                .query(String.class)
                .list();
    }

    public void prune(UUID userId, int keep) {
        jdbc.sql("""
                        delete from user_interests
                        where user_id = :userId
                          and term not in (
                              select term from user_interests
                              where user_id = :userId
                              order by abs(weight) desc, term
                              limit :keep)
                        """)
                .param("userId", userId)
                .param("keep", keep)
                .update();
    }
}
