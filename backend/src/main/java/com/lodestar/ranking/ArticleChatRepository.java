package com.lodestar.ranking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class ArticleChatRepository {

    private final JdbcClient jdbc;

    public ArticleChatRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record ChatMessage(String role, String content, Instant createdAt) {
    }

    public void add(UUID userId, long articleId, String role, String content) {
        jdbc.sql("""
                        insert into article_chat_messages (user_id, article_id, role, content)
                        values (:userId, :articleId, :role, :content)
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .param("role", role)
                .param("content", content)
                .update();
    }

    public List<ChatMessage> history(UUID userId, long articleId, int limit) {
        return jdbc.sql("""
                        select role, content, created_at
                        from article_chat_messages
                        where user_id = :userId and article_id = :articleId
                        order by created_at asc, id asc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .param("limit", limit)
                .query((rs, rowNum) -> new ChatMessage(
                        rs.getString("role"),
                        rs.getString("content"),
                        rs.getTimestamp("created_at").toInstant()))
                .list();
    }
}
