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

    public record ArticleText(String title, String summary) {
    }

    public List<ArticleText> recentArticles(UUID userId, String action, int limit) {
        return jdbc.sql("""
                        select a.title, coalesce(a.ai_summary, a.summary, '') as summary
                        from feedback fb
                        join articles a on a.id = fb.article_id
                        where fb.user_id = :userId and fb.action = :action
                        order by fb.updated_at desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("action", action)
                .param("limit", limit)
                .query((rs, rowNum) -> new ArticleText(
                        rs.getString("title"),
                        rs.getString("summary")))
                .list();
    }

    public boolean isFeedbackAllowed(UUID userId, long articleId, String popularFeedUrl) {
        Integer count = jdbc.sql("""
                        select count(*) from articles a
                        join feeds f on f.id = a.feed_id
                        left join subscriptions s
                            on s.feed_id = a.feed_id and s.user_id = :userId
                        where a.id = :articleId
                          and (s.user_id is not null or f.feed_url = :popularFeedUrl)
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .param("popularFeedUrl", popularFeedUrl)
                .query(Integer.class)
                .single();
        return count != null && count > 0;
    }

    public List<Long> excludedArticleIds(UUID userId) {
        return jdbc.sql("""
                        select article_id from feedback
                        where user_id = :userId and action in ('hide', 'dislike')
                        """)
                .param("userId", userId)
                .query(Long.class)
                .list();
    }
}
