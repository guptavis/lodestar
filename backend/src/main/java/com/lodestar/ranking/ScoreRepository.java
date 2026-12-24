package com.lodestar.ranking;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class ScoreRepository {

    private final JdbcClient jdbc;

    public ScoreRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void upsertAll(
            UUID userId,
            int profileVersion,
            int rankingVersion,
            String model,
            List<ScoreResult> scores,
            Instant scoredAt) {
        for (ScoreResult score : scores) {
            jdbc.sql("""
                            insert into article_scores (user_id, article_id, relevance,
                                reason, model, profile_version, ranking_version, scored_at)
                            values (:userId, :articleId, :relevance, :reason,
                                :model, :version, :rankingVersion, :scoredAt)
                            on conflict (user_id, article_id) do update set
                                relevance = excluded.relevance,
                                reason = excluded.reason,
                                model = excluded.model,
                                profile_version = excluded.profile_version,
                                ranking_version = excluded.ranking_version,
                                scored_at = excluded.scored_at
                            """)
                    .param("userId", userId)
                    .param("articleId", score.articleId())
                    .param("relevance", score.relevance())
                    .param("reason", score.reason())
                    .param("model", model)
                    .param("version", profileVersion)
                    .param("rankingVersion", rankingVersion)
                    .param("scoredAt", Timestamp.from(scoredAt))
                    .update();
        }
    }

    public int countScoredSince(UUID userId, Instant since) {
        Integer count = jdbc.sql("""
                        select count(*) from article_scores
                        where user_id = :userId and scored_at >= :since
                        """)
                .param("userId", userId)
                .param("since", Timestamp.from(since))
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }

    public List<ScoredItem> findItems(
            UUID userId,
            int profileVersion,
            int minScore,
            Long feedId,
            Instant since,
            int offset,
            int limit) {
        StringBuilder sql = new StringBuilder("""
                select * from (
                    select distinct on (a.id)
                        a.id as article_id, a.feed_id, a.title, a.link,
                        f.title as feed_title,
                        coalesce(a.published_at, a.fetched_at) as published_at,
                        sc.relevance, coalesce(a.ai_summary, sc.summary) as summary, sc.reason,
                        fb.action as feedback
                    from article_scores sc
                    join articles a on a.id = sc.article_id
                    join feeds f on f.id = a.feed_id
                    left join feedback fb on fb.user_id = :userId and fb.article_id = a.id
                    where sc.user_id = :userId
                      and sc.profile_version <= :version
                      and sc.relevance >= :minScore
                      and (fb.action is null or fb.action not in ('hide', 'dislike'))
                      and not exists (
                          select 1 from article_reading ar
                          where ar.user_id = :userId and ar.article_id = a.id)
                """);
        if (feedId != null) {
            sql.append(" and a.feed_id = :feedId\n");
        }
        if (since != null) {
            sql.append(" and coalesce(a.published_at, a.fetched_at) >= :since\n");
        }
        sql.append("""
                    order by a.id, sc.profile_version desc
                ) t
                order by t.relevance desc, t.published_at desc, t.article_id desc
                limit :limit offset :offset
                """);
        JdbcClient.StatementSpec statement = jdbc.sql(sql.toString())
                .param("userId", userId)
                .param("version", profileVersion)
                .param("minScore", minScore)
                .param("limit", limit)
                .param("offset", offset);
        if (feedId != null) {
            statement = statement.param("feedId", feedId);
        }
        if (since != null) {
            statement = statement.param("since", Timestamp.from(since));
        }
        return statement.query((rs, rowNum) -> new ScoredItem(
                        rs.getLong("article_id"),
                        rs.getLong("feed_id"),
                        rs.getString("title"),
                        rs.getString("link"),
                        rs.getString("feed_title"),
                        rs.getTimestamp("published_at").toInstant(),
                        rs.getInt("relevance"),
                        rs.getString("summary"),
                        rs.getString("reason"),
                        rs.getString("feedback")))
                .list();
    }
}
