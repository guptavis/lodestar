package com.lodestar.learning;

import com.lodestar.article.ArticleDetail;
import com.lodestar.common.VectorUtils;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class LearningTrackRepository {

    private final JdbcClient jdbc;

    public LearningTrackRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<LearningTrack> findByUser(UUID userId) {
        return jdbc.sql("""
                        select * from learning_tracks
                        where user_id = :userId
                        order by created_at desc, id desc
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> mapTrack(rs))
                .list();
    }

    public List<LearningTrack> findWithGoals(UUID userId) {
        return jdbc.sql("""
                        select * from learning_tracks
                        where user_id = :userId
                          and goal is not null
                          and btrim(goal) <> ''
                        order by created_at desc, id desc
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> mapTrack(rs))
                .list();
    }

    public List<float[]> findGoalEmbeddings(UUID userId) {
        return jdbc.sql("""
                        select goal_embedding::text as value
                        from learning_tracks
                        where user_id = :userId and goal_embedding is not null
                        order by id
                        """)
                .param("userId", userId)
                .query(String.class)
                .list()
                .stream()
                .map(VectorUtils::parse)
                .filter(java.util.Objects::nonNull)
                .toList();
    }

    public Optional<LearningTrack> findByIdForUser(UUID userId, long trackId) {
        return jdbc.sql("""
                        select * from learning_tracks
                        where id = :trackId and user_id = :userId
                        """)
                .param("trackId", trackId)
                .param("userId", userId)
                .query((rs, rowNum) -> mapTrack(rs))
                .list()
                .stream()
                .findFirst();
    }

    public LearningTrack insert(UUID userId, String title, String goal) {
        return jdbc.sql("""
                        insert into learning_tracks (user_id, title, goal)
                        values (:userId, :title, :goal)
                        returning *
                        """)
                .param("userId", userId)
                .param("title", title)
                .param("goal", goal)
                .query((rs, rowNum) -> mapTrack(rs))
                .single();
    }

    public int update(UUID userId, long trackId, String title, String goal) {
        return jdbc.sql("""
                        update learning_tracks
                        set title = :title, goal = :goal,
                            goal_embedding = null, goal_embedding_model = null,
                            goal_embedded_at = null, updated_at = now()
                        where id = :trackId and user_id = :userId
                        """)
                .param("userId", userId)
                .param("trackId", trackId)
                .param("title", title)
                .param("goal", goal)
                .update();
    }

    public int updateGoalEmbedding(
            UUID userId,
            long trackId,
            String title,
            String goal,
            float[] embedding,
            String model) {
        return jdbc.sql("""
                        update learning_tracks
                        set goal_embedding = cast(:embedding as vector),
                            goal_embedding_model = :model,
                            goal_embedded_at = now()
                        where id = :trackId and user_id = :userId
                          and title = :title and goal is not distinct from :goal
                        """)
                .param("userId", userId)
                .param("trackId", trackId)
                .param("title", title)
                .param("goal", goal)
                .param("embedding", VectorUtils.toSql(embedding))
                .param("model", model)
                .update();
    }

    public int delete(UUID userId, long trackId) {
        return jdbc.sql("""
                        delete from learning_tracks
                        where id = :trackId and user_id = :userId
                        """)
                .param("trackId", trackId)
                .param("userId", userId)
                .update();
    }

    public List<LearningTrackItem> findItems(long trackId) {
        return jdbc.sql("""
                        select * from learning_track_items
                        where track_id = :trackId
                        order by created_at asc, id asc
                        """)
                .param("trackId", trackId)
                .query((rs, rowNum) -> mapItem(rs))
                .list();
    }

    public Optional<LearningTrackItem> findItem(long trackId, long itemId) {
        return jdbc.sql("""
                        select * from learning_track_items
                        where track_id = :trackId and id = :itemId
                        """)
                .param("trackId", trackId)
                .param("itemId", itemId)
                .query((rs, rowNum) -> mapItem(rs))
                .list()
                .stream()
                .findFirst();
    }

    public long insertItem(long trackId, ArticleDetail article) {
        return jdbc.sql("""
                        insert into learning_track_items
                            (track_id, article_id, title, link, source)
                        values (:trackId, :articleId, :title, :link, :source)
                        returning id
                        """)
                .param("trackId", trackId)
                .param("articleId", article.articleId())
                .param("title", article.title() == null ? "" : article.title())
                .param("link", article.link())
                .param("source", article.source())
                .query(Long.class)
                .single();
    }

    public void touch(long trackId) {
        jdbc.sql("""
                        update learning_tracks set updated_at = now()
                        where id = :trackId
                        """)
                .param("trackId", trackId)
                .update();
    }

    public Optional<LearningTrackItem> setItemCompleted(
            long trackId, long itemId, boolean completed) {
        jdbc.sql("""
                        update learning_track_items
                        set completed_at = case when :completed then now() else null end
                        where id = :itemId and track_id = :trackId
                        """)
                .param("trackId", trackId)
                .param("itemId", itemId)
                .param("completed", completed)
                .update();
        return findItem(trackId, itemId);
    }

    public int deleteItem(long trackId, long itemId) {
        return jdbc.sql("""
                        delete from learning_track_items
                        where id = :itemId and track_id = :trackId
                        """)
                .param("trackId", trackId)
                .param("itemId", itemId)
                .update();
    }

    public int markCompletedForArticle(UUID userId, long articleId) {
        return jdbc.sql("""
                        update learning_track_items i
                        set completed_at = now()
                        from learning_tracks t
                        where i.track_id = t.id
                          and t.user_id = :userId
                          and i.article_id = :articleId
                          and i.completed_at is null
                          and (select count(*) from article_questions q
                               where q.article_id = :articleId) > 0
                          and (select count(distinct rc.question_id)
                               from review_cards rc
                               join article_questions q on q.id = rc.question_id
                               where rc.user_id = :userId
                                 and q.article_id = :articleId)
                              >= (select count(*) from article_questions q
                                  where q.article_id = :articleId)
                        """)
                .param("userId", userId)
                .param("articleId", articleId)
                .update();
    }

    private LearningTrack mapTrack(ResultSet rs) throws SQLException {
        return new LearningTrack(
                rs.getLong("id"),
                rs.getObject("user_id", UUID.class),
                rs.getString("title"),
                rs.getString("goal"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
    }

    private LearningTrackItem mapItem(ResultSet rs) throws SQLException {
        Timestamp completed = rs.getTimestamp("completed_at");
        return new LearningTrackItem(
                rs.getLong("id"),
                rs.getLong("track_id"),
                rs.getObject("article_id") == null ? null : rs.getLong("article_id"),
                rs.getString("title"),
                rs.getString("link"),
                rs.getString("source"),
                completed == null ? null : completed.toInstant(),
                rs.getTimestamp("created_at").toInstant());
    }
}
