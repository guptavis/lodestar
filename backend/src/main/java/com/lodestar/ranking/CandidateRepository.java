package com.lodestar.ranking;

import com.lodestar.article.Article;
import com.lodestar.article.ArticleRepository;
import com.lodestar.auth.UserRepository;
import com.lodestar.common.VectorUtils;
import com.lodestar.learning.LearningTrackRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class CandidateRepository {

    private static final String ELIGIBLE = """
            from articles a
            join feeds f on f.id = a.feed_id
            join subscriptions s on s.feed_id = a.feed_id and s.user_id = :userId
            join users u on u.id = :userId
            left join article_scores sc
                on sc.user_id = :userId and sc.article_id = a.id
            where coalesce(a.published_at, a.fetched_at) > now() - make_interval(days => :window)
              and a.embedding is not null
              and not exists (
                  select 1 from feedback fb
                  where fb.user_id = :userId and fb.article_id = a.id
                    and fb.action in ('hide', 'dislike'))
              and not exists (
                  select 1 from article_reading ar
                  where ar.user_id = :userId and ar.article_id = a.id)
              and (sc.article_id is null or sc.ranking_version < u.ranking_version)
            """;

    private static final double GOAL_WEIGHT = 0.5;

    private final JdbcClient jdbc;
    private final UserRepository users;
    private final LearningTrackRepository tracks;

    public CandidateRepository(
            JdbcClient jdbc,
            UserRepository users,
            LearningTrackRepository tracks) {
        this.jdbc = jdbc;
        this.users = users;
        this.tracks = tracks;
    }

    public record Candidate(Article article, String feedTitle) {
    }

    public List<Candidate> findCandidates(UUID userId, int limit, int windowDays) {
        float[] taste = users.findTasteVector(userId).orElse(null);
        float[] goal = goalVector(userId);
        String recency = "coalesce(a.published_at, a.fetched_at) desc, a.id";
        String relevanceOrder;
        if (taste != null && goal != null) {
            relevanceOrder = "(a.embedding <=> cast(:taste as vector)) + "
                    + GOAL_WEIGHT + " * (a.embedding <=> cast(:goal as vector)), " + recency;
        } else if (taste != null) {
            relevanceOrder = "a.embedding <=> cast(:taste as vector), " + recency;
        } else if (goal != null) {
            relevanceOrder = "a.embedding <=> cast(:goal as vector), " + recency;
        } else {
            relevanceOrder = recency;
        }
        String order = "order by (sc.article_id is not null) desc, " + relevanceOrder;
        JdbcClient.StatementSpec statement =
                jdbc.sql("select a.*, f.title as feed_title " + ELIGIBLE + order + " limit :limit")
                        .param("userId", userId)
                        .param("window", windowDays)
                        .param("limit", limit);
        if (taste != null) {
            statement = statement.param("taste", VectorUtils.toSql(taste));
        }
        if (goal != null) {
            statement = statement.param("goal", VectorUtils.toSql(goal));
        }
        return statement
                .query((rs, rowNum) -> new Candidate(
                        ArticleRepository.MAPPER.mapRow(rs, rowNum),
                        rs.getString("feed_title")))
                .list();
    }

    private float[] goalVector(UUID userId) {
        List<float[]> embeddings = tracks.findGoalEmbeddings(userId);
        if (embeddings.isEmpty()) {
            return null;
        }
        return VectorUtils.normalize(VectorUtils.mean(embeddings));
    }

    public List<UUID> usersWithCandidates(int windowDays) {
        return jdbc.sql("""
                        select distinct s.user_id
                        from subscriptions s
                        join articles a on a.feed_id = s.feed_id
                        join users u on u.id = s.user_id
                        where coalesce(a.published_at, a.fetched_at)
                                > now() - make_interval(days => :window)
                          and a.embedding is not null
                          and u.interest_profile is not null
                          and not exists (
                              select 1 from feedback fb
                              where fb.user_id = s.user_id and fb.article_id = a.id
                                and fb.action in ('hide', 'dislike'))
                          and not exists (
                              select 1 from article_reading ar
                              where ar.user_id = s.user_id and ar.article_id = a.id)
                          and not exists (
                              select 1 from article_scores sc
                              where sc.user_id = s.user_id and sc.article_id = a.id
                                and sc.ranking_version >= u.ranking_version)
                        """)
                .param("window", windowDays)
                .query(UUID.class)
                .list();
    }
}
