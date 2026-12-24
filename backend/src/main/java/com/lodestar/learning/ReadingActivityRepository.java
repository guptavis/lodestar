package com.lodestar.learning;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class ReadingActivityRepository {

    private final JdbcClient jdbc;

    public ReadingActivityRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record ReadArticle(
            long articleId,
            String title,
            String source,
            String summary,
            Instant lastReadAt
    ) {
    }

    public void recordRead(UUID userId, long articleId) {
        jdbc.sql("""
                        insert into article_reading (user_id, article_id)
                        values (:userId, :articleId)
                        on conflict (user_id, article_id) do update set last_read_at = now()
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .update();
    }

    public int countReadBetween(UUID userId, Instant start, Instant end) {
        Integer count = jdbc.sql("""
                        select count(*)
                        from article_reading
                        where user_id = :userId
                          and last_read_at >= :start
                          and last_read_at < :end
                        """)
                .param("userId", userId)
                .param("start", Timestamp.from(start))
                .param("end", Timestamp.from(end))
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }

    public List<ReadArticle> findReadBetween(UUID userId, Instant start, Instant end, int limit) {
        return jdbc.sql("""
                        select a.id as article_id, a.title,
                            coalesce(f.title, f.feed_url) as source,
                            coalesce(a.detailed_summary, a.ai_summary, a.summary) as summary,
                            r.last_read_at
                        from article_reading r
                        join articles a on a.id = r.article_id
                        join feeds f on f.id = a.feed_id
                        where r.user_id = :userId
                          and r.last_read_at >= :start
                          and r.last_read_at < :end
                        order by r.last_read_at desc, a.id desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("start", Timestamp.from(start))
                .param("end", Timestamp.from(end))
                .param("limit", limit)
                .query((rs, rowNum) -> new ReadArticle(
                        rs.getLong("article_id"),
                        rs.getString("title"),
                        rs.getString("source"),
                        rs.getString("summary"),
                        rs.getTimestamp("last_read_at").toInstant()))
                .list();
    }
}
