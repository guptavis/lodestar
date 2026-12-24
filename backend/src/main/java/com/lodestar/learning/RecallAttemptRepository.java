package com.lodestar.learning;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Repository
public class RecallAttemptRepository {

    private final JdbcClient jdbc;

    public RecallAttemptRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record ArticleQuestionSummary(long articleId, String title, int questionCount) {
    }

    public void insertPractice(
            long cardId,
            UUID userId,
            long questionId,
            int selectedIndex,
            boolean correct,
            Instant practicedAt) {
        jdbc.sql("""
                        insert into practice_attempts
                            (card_id, user_id, question_id, selected_index, correct, practiced_at)
                        values (:cardId, :userId, :questionId, :selectedIndex, :correct, :practicedAt)
                        """)
                .param("cardId", cardId)
                .param("userId", userId)
                .param("questionId", questionId)
                .param("selectedIndex", selectedIndex)
                .param("correct", correct)
                .param("practicedAt", Timestamp.from(practicedAt))
                .update();
    }

    public Map<Long, List<MasteryService.Attempt>> attemptsByQuestion(UUID userId) {
        List<StoredAttempt> rows = jdbc.sql("""
                        select question_id, correct, attempted_at, source_order, source_id
                        from (
                            select question_id, correct, reviewed_at as attempted_at,
                                0 as source_order, id as source_id
                            from review_logs
                            where user_id = :userId
                            union all
                            select question_id, correct, practiced_at as attempted_at,
                                1 as source_order, id as source_id
                            from practice_attempts
                            where user_id = :userId
                        ) attempts
                        order by attempted_at asc, source_order asc, source_id asc
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> new StoredAttempt(
                        rs.getLong("question_id"),
                        rs.getBoolean("correct"),
                        rs.getTimestamp("attempted_at").toInstant()))
                .list();
        Map<Long, List<MasteryService.Attempt>> result = new LinkedHashMap<>();
        for (StoredAttempt row : rows) {
            result.computeIfAbsent(row.questionId(), ignored -> new ArrayList<>())
                    .add(new MasteryService.Attempt(row.correct(), row.attemptedAt()));
        }
        return result;
    }

    public List<MasteryService.Attempt> attemptsForQuestion(UUID userId, long questionId) {
        return jdbc.sql("""
                        select correct, attempted_at, source_order, source_id
                        from (
                            select correct, reviewed_at as attempted_at,
                                0 as source_order, id as source_id
                            from review_logs
                            where user_id = :userId and question_id = :questionId
                            union all
                            select correct, practiced_at as attempted_at,
                                1 as source_order, id as source_id
                            from practice_attempts
                            where user_id = :userId and question_id = :questionId
                        ) attempts
                        order by attempted_at asc, source_order asc, source_id asc
                        """)
                .param("userId", userId)
                .param("questionId", questionId)
                .query((rs, rowNum) -> new MasteryService.Attempt(
                        rs.getBoolean("correct"),
                        rs.getTimestamp("attempted_at").toInstant()))
                .list();
    }

    public List<ArticleQuestionSummary> articleQuestionSummaries(UUID userId) {
        return jdbc.sql("""
                        select q.article_id,
                            coalesce(max(q.source_title), max(a.title), 'Untitled') as title,
                            count(*) as question_count
                        from article_questions q
                        left join articles a on a.id = q.article_id
                        where q.article_id in (
                            select distinct q2.article_id
                            from article_questions q2
                            join review_cards rc on rc.question_id = q2.id
                            where rc.user_id = :userId and q2.article_id is not null
                        )
                        group by q.article_id
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> new ArticleQuestionSummary(
                        rs.getLong("article_id"),
                        rs.getString("title"),
                        rs.getInt("question_count")))
                .list();
    }

    private record StoredAttempt(long questionId, boolean correct, Instant attemptedAt) {
    }
}
