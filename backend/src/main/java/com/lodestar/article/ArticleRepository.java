package com.lodestar.article;

import com.lodestar.common.VectorUtils;
import com.lodestar.feed.ParsedEntry;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ArticleRepository {

    public static final RowMapper<Article> MAPPER = (rs, rowNum) -> new Article(
            rs.getLong("id"),
            rs.getLong("feed_id"),
            rs.getString("guid"),
            rs.getString("title"),
            rs.getString("link"),
            rs.getString("summary"),
            rs.getString("content"),
            rs.getString("full_content"),
            rs.getTimestamp("full_content_fetched_at") == null
                    ? null : rs.getTimestamp("full_content_fetched_at").toInstant(),
            rs.getTimestamp("published_at") == null
                    ? null : rs.getTimestamp("published_at").toInstant(),
            rs.getTimestamp("fetched_at").toInstant(),
            VectorUtils.parse(rs.getString("embedding")),
            rs.getString("embedding_model"),
            rs.getTimestamp("embedded_at") == null
                    ? null : rs.getTimestamp("embedded_at").toInstant(),
            rs.getString("ai_summary"),
            rs.getString("detailed_summary"));

    private final JdbcClient jdbc;

    public ArticleRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long upsert(long feedId, ParsedEntry entry) {
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, link, summary, content, published_at)
                        values (:feedId, :guid, :title, :link, :summary, :content, :publishedAt)
                        on conflict (feed_id, guid) do update set
                            title = excluded.title,
                            link = coalesce(excluded.link, articles.link),
                            summary = excluded.summary,
                            content = excluded.content,
                            published_at = coalesce(excluded.published_at, articles.published_at),
                            full_content = case when
                                (articles.title, articles.summary, articles.content)
                                    is distinct from
                                (excluded.title, excluded.summary, excluded.content)
                                then null else articles.full_content end,
                            full_content_fetched_at = case when
                                (articles.title, articles.summary, articles.content)
                                    is distinct from
                                (excluded.title, excluded.summary, excluded.content)
                                then null else articles.full_content_fetched_at end,
                            embedding = case when
                                (articles.title, articles.summary, articles.content)
                                    is distinct from
                                (excluded.title, excluded.summary, excluded.content)
                                then null else articles.embedding end,
                            embedding_model = case when
                                (articles.title, articles.summary, articles.content)
                                    is distinct from
                                (excluded.title, excluded.summary, excluded.content)
                                then null else articles.embedding_model end,
                            embedded_at = case when
                                (articles.title, articles.summary, articles.content)
                                    is distinct from
                                (excluded.title, excluded.summary, excluded.content)
                                then null else articles.embedded_at end
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", entry.guid())
                .param("title", entry.title())
                .param("link", entry.link())
                .param("summary", entry.summary())
                .param("content", entry.content())
                .param("publishedAt",
                        entry.publishedAt() == null ? null : Timestamp.from(entry.publishedAt()))
                .query(Long.class)
                .single();
    }

    public Optional<Article> findById(long id) {
        return jdbc.sql("select * from articles where id = :id")
                .param("id", id)
                .query(MAPPER)
                .list()
                .stream()
                .findFirst();
    }

    public Optional<ArticleDetail> findDetailById(long id) {
        return jdbc.sql("""
                        select a.id as article_id, a.title, a.link,
                            coalesce(f.title, f.feed_url) as source,
                            coalesce(a.published_at, a.fetched_at) as published_at
                        from articles a
                        join feeds f on f.id = a.feed_id
                        where a.id = :id
                        """)
                .param("id", id)
                .query((rs, rowNum) -> new ArticleDetail(
                        rs.getLong("article_id"),
                        rs.getString("title"),
                        rs.getString("link"),
                        rs.getString("source"),
                        rs.getTimestamp("published_at").toInstant()))
                .list()
                .stream()
                .findFirst();
    }

    public Optional<Long> findIdByLink(String link) {
        return jdbc.sql("select id from articles where link = :link order by id limit 1")
                .param("link", link)
                .query(Long.class)
                .optional();
    }

    public List<Article> findUnembedded(long feedId, int limit) {
        return jdbc.sql("""
                        select * from articles
                        where feed_id = :feedId and embedding is null
                        order by id
                        limit :limit
                        """)
                .param("feedId", feedId)
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    public int countUnembedded(long feedId) {
        Integer count = jdbc.sql("""
                        select count(*) from articles
                        where feed_id = :feedId and embedding is null
                        """)
                .param("feedId", feedId)
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }

    public void updateEmbedding(long id, float[] embedding, String model) {
        jdbc.sql("""
                        update articles set embedding = cast(:embedding as vector),
                            embedding_model = :model, embedded_at = now()
                        where id = :id
                        """)
                .param("embedding", VectorUtils.toSql(embedding))
                .param("model", model)
                .param("id", id)
                .update();
    }

    public record FeedbackEmbedding(float[] embedding, Instant updatedAt) {
    }

    public List<float[]> findEmbeddingsForFeedback(UUID userId, String action) {
        return findFeedbackEmbeddings(userId, action).stream()
                .map(FeedbackEmbedding::embedding)
                .toList();
    }

    public List<FeedbackEmbedding> findFeedbackEmbeddings(UUID userId, String action) {
        return jdbc.sql("""
                        select a.embedding::text as value, fb.updated_at
                        from feedback fb
                        join articles a on a.id = fb.article_id
                        where fb.user_id = :userId and fb.action = :action
                            and a.embedding is not null
                        order by fb.updated_at desc
                        """)
                .param("userId", userId)
                .param("action", action)
                .query((rs, rowNum) -> new FeedbackEmbedding(
                        VectorUtils.parse(rs.getString("value")),
                        rs.getTimestamp("updated_at").toInstant()))
                .list()
                .stream()
                .filter(item -> item.embedding() != null)
                .toList();
    }

    public void updateAiSummary(long id, String summary) {
        jdbc.sql("update articles set ai_summary = :summary where id = :id")
                .param("summary", summary)
                .param("id", id)
                .update();
    }

    public void updateDetailedSummary(long id, String summary) {
        jdbc.sql("update articles set detailed_summary = :summary where id = :id")
                .param("summary", summary)
                .param("id", id)
                .update();
    }

    public boolean isSubscribed(UUID userId, long articleId) {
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

    public boolean isSubscribedOrPublicFeed(UUID userId, long articleId, String publicFeedUrl) {
        Integer count = jdbc.sql("""
                        select count(*) from articles a
                        join feeds f on f.id = a.feed_id
                        left join subscriptions s
                            on s.feed_id = a.feed_id and s.user_id = :userId
                        where a.id = :articleId
                          and (s.user_id is not null or f.feed_url = :publicFeedUrl)
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .param("publicFeedUrl", publicFeedUrl)
                .query(Integer.class)
                .single();
        return count != null && count > 0;
    }

    public void updateFullContent(long id, String fullContent, Instant fetchedAt) {
        jdbc.sql("""
                        update articles set full_content = :content,
                            full_content_fetched_at = :fetchedAt
                        where id = :id
                        """)
                .param("content", fullContent)
                .param("fetchedAt", Timestamp.from(fetchedAt))
                .param("id", id)
                .update();
    }
}
