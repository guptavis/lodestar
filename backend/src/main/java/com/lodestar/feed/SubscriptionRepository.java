package com.lodestar.feed;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class SubscriptionRepository {

    private final JdbcClient jdbc;

    public SubscriptionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean subscribe(UUID userId, long feedId) {
        int inserted = jdbc.sql("""
                        insert into subscriptions (user_id, feed_id)
                        values (:userId, :feedId)
                        on conflict do nothing
                        """)
                .param("userId", userId)
                .param("feedId", feedId)
                .update();
        return inserted > 0;
    }

    public List<Feed> findForUser(UUID userId) {
        return jdbc.sql("""
                        select f.* from subscriptions s
                        join feeds f on f.id = s.feed_id
                        where s.user_id = :userId
                        order by f.title nulls last, f.id
                        """)
                .param("userId", userId)
                .query(FeedRepository.MAPPER)
                .list();
    }

    public boolean exists(UUID userId, long feedId) {
        Integer count = jdbc.sql("""
                        select count(*) from subscriptions
                        where user_id = :userId and feed_id = :feedId
                        """)
                .param("userId", userId)
                .param("feedId", feedId)
                .query(Integer.class)
                .single();
        return count != null && count > 0;
    }

    public boolean unsubscribe(UUID userId, long feedId) {
        return jdbc.sql("""
                        delete from subscriptions
                        where user_id = :userId and feed_id = :feedId
                        """)
                .param("userId", userId)
                .param("feedId", feedId)
                .update() > 0;
    }

    public List<Long> feedIdsForUser(UUID userId) {
        return jdbc.sql("""
                        select feed_id from subscriptions
                        where user_id = :userId order by feed_id
                        """)
                .param("userId", userId)
                .query(Long.class)
                .list();
    }
}
