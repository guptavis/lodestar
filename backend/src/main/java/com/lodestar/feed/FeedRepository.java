package com.lodestar.feed;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public class FeedRepository {

    static final RowMapper<Feed> MAPPER = (rs, rowNum) -> new Feed(
            rs.getLong("id"),
            rs.getString("feed_url"),
            rs.getString("site_url"),
            rs.getString("title"),
            rs.getString("description"),
            rs.getTimestamp("last_polled_at") == null
                    ? null : rs.getTimestamp("last_polled_at").toInstant(),
            rs.getString("last_error"),
            rs.getInt("consecutive_failures"),
            rs.getString("etag"),
            rs.getString("last_modified"),
            rs.getTimestamp("created_at").toInstant());

    private final JdbcClient jdbc;

    public FeedRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long upsert(String feedUrl, String siteUrl, String title, String description) {
        return jdbc.sql("""
                        insert into feeds (feed_url, site_url, title, description)
                        values (:url, :site, :title, :description)
                        on conflict (feed_url) do update set
                            site_url = coalesce(excluded.site_url, feeds.site_url),
                            title = coalesce(excluded.title, feeds.title),
                            description = coalesce(excluded.description, feeds.description)
                        returning id
                        """)
                .param("url", feedUrl)
                .param("site", siteUrl)
                .param("title", title)
                .param("description", description)
                .query(Long.class)
                .single();
    }

    public Optional<Feed> findById(long id) {
        return jdbc.sql("select * from feeds where id = :id")
                .param("id", id)
                .query(MAPPER)
                .list()
                .stream()
                .findFirst();
    }

    public Optional<Feed> findByUrl(String feedUrl) {
        return jdbc.sql("select * from feeds where feed_url = :url")
                .param("url", feedUrl)
                .query(MAPPER)
                .list()
                .stream()
                .findFirst();
    }

    public void recordSuccess(long id, String etag, String lastModified, Instant polledAt) {
        jdbc.sql("""
                        update feeds set last_polled_at = :polledAt, last_error = null,
                            consecutive_failures = 0, etag = :etag, last_modified = :lastModified
                        where id = :id
                        """)
                .param("polledAt", Timestamp.from(polledAt))
                .param("etag", etag)
                .param("lastModified", lastModified)
                .param("id", id)
                .update();
    }

    public void recordNotModified(long id, Instant polledAt) {
        jdbc.sql("""
                        update feeds set last_polled_at = :polledAt, last_error = null,
                            consecutive_failures = 0
                        where id = :id
                        """)
                .param("polledAt", Timestamp.from(polledAt))
                .param("id", id)
                .update();
    }

    public void recordFailure(long id, String error, Instant polledAt) {
        jdbc.sql("""
                        update feeds set last_polled_at = :polledAt, last_error = :error,
                            consecutive_failures = consecutive_failures + 1
                        where id = :id
                        """)
                .param("polledAt", Timestamp.from(polledAt))
                .param("error", error)
                .param("id", id)
                .update();
    }

    public List<Long> findPollable(Instant cutoff) {
        return jdbc.sql("""
                        select id from feeds
                        where last_polled_at is null or last_polled_at < :cutoff
                        order by id
                        """)
                .param("cutoff", Timestamp.from(cutoff))
                .query(Long.class)
                .list();
    }
}
