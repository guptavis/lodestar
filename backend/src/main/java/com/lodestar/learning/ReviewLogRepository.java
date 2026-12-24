package com.lodestar.learning;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public class ReviewLogRepository {

    private final JdbcClient jdbc;

    public ReviewLogRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record ReviewStats(int total, int correct) {
    }

    public void insert(
            long cardId,
            UUID userId,
            long questionId,
            int rating,
            int selectedIndex,
            boolean correct,
            Instant reviewedAt,
            Double stability,
            Double difficulty,
            Instant dueAt) {
        jdbc.sql("""
                        insert into review_logs
                            (card_id, user_id, question_id, rating, selected_index, correct,
                             reviewed_at, stability, difficulty, due_at)
                        values (:cardId, :userId, :questionId, :rating, :selectedIndex, :correct,
                            :reviewedAt, :stability, :difficulty, :dueAt)
                        """)
                .param("cardId", cardId)
                .param("userId", userId)
                .param("questionId", questionId)
                .param("rating", rating)
                .param("selectedIndex", selectedIndex)
                .param("correct", correct)
                .param("reviewedAt", Timestamp.from(reviewedAt))
                .param("stability", stability)
                .param("difficulty", difficulty)
                .param("dueAt", Timestamp.from(dueAt))
                .update();
    }

    public ReviewStats statsBetween(UUID userId, Instant start, Instant end) {
        return jdbc.sql("""
                        select count(*) as total,
                            count(*) filter (where correct) as correct
                        from review_logs
                        where user_id = :userId
                          and reviewed_at >= :start
                          and reviewed_at < :end
                        """)
                .param("userId", userId)
                .param("start", Timestamp.from(start))
                .param("end", Timestamp.from(end))
                .query((rs, rowNum) -> new ReviewStats(
                        rs.getInt("total"),
                        rs.getInt("correct")))
                .single();
    }

    public List<String> findMissedPromptsBetween(
            UUID userId, Instant start, Instant end, int limit) {
        return jdbc.sql("""
                        select q.prompt
                        from review_logs rl
                        join article_questions q on q.id = rl.question_id
                        where rl.user_id = :userId
                          and rl.reviewed_at >= :start
                          and rl.reviewed_at < :end
                          and not rl.correct
                        group by q.id, q.prompt
                        order by max(rl.reviewed_at) desc, q.id desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("start", Timestamp.from(start))
                .param("end", Timestamp.from(end))
                .param("limit", limit)
                .query(String.class)
                .list();
    }
}
