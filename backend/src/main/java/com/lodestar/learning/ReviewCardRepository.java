package com.lodestar.learning;

import io.github.openspacedrepetition.Scheduler;

import java.time.Clock;
import java.time.Instant;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.openspacedrepetition.State;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

@Repository
public class ReviewCardRepository {

    private static final TypeReference<List<String>> OPTIONS_TYPE = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final ObjectMapper objectMapper;

    public ReviewCardRepository(JdbcClient jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public record DueReviewCard(
            long cardId,
            long questionId,
            String prompt,
            List<String> options,
            String sourceTitle,
            String sourceUrl,
            Long articleId,
            Instant dueAt
    ) {
    }

    public Optional<ReviewCardState> findByUserAndQuestion(UUID userId, long questionId) {
        return jdbc.sql("""
                        select * from review_cards
                        where user_id = :userId and question_id = :questionId
                        """)
                .param("userId", userId)
                .param("questionId", questionId)
                .query((rs, rowNum) -> mapCard(rs))
                .list()
                .stream()
                .findFirst();
    }

    public Optional<ReviewCardState> findByUserAndQuestionForUpdate(UUID userId, long questionId) {
        return jdbc.sql("""
                        select * from review_cards
                        where user_id = :userId and question_id = :questionId
                        for update
                        """)
                .param("userId", userId)
                .param("questionId", questionId)
                .query((rs, rowNum) -> mapCard(rs))
                .list()
                .stream()
                .findFirst();
    }

    public long insert(
            UUID userId,
            long questionId,
            State state,
            Integer step,
            Double stability,
            Double difficulty,
            Instant dueAt,
            Instant lastReviewAt,
            int reps,
            int lapses) {
        return jdbc.sql("""
                        insert into review_cards
                            (user_id, question_id, state, step, stability, difficulty,
                             due_at, last_review_at, reps, lapses)
                        values (:userId, :questionId, :state, :step, :stability, :difficulty,
                            :dueAt, :lastReviewAt, :reps, :lapses)
                        returning id
                        """)
                .param("userId", userId)
                .param("questionId", questionId)
                .param("state", state.name())
                .param("step", step)
                .param("stability", stability)
                .param("difficulty", difficulty)
                .param("dueAt", toTimestamp(dueAt))
                .param("lastReviewAt", toTimestamp(lastReviewAt))
                .param("reps", reps)
                .param("lapses", lapses)
                .query(Long.class)
                .single();
    }

    public void update(
            long id,
            State state,
            Integer step,
            Double stability,
            Double difficulty,
            Instant dueAt,
            Instant lastReviewAt,
            int reps,
            int lapses) {
        jdbc.sql("""
                        update review_cards set
                            state = :state, step = :step, stability = :stability,
                            difficulty = :difficulty, due_at = :dueAt,
                            last_review_at = :lastReviewAt, reps = :reps,
                            lapses = :lapses, updated_at = now()
                        where id = :id
                        """)
                .param("id", id)
                .param("state", state.name())
                .param("step", step)
                .param("stability", stability)
                .param("difficulty", difficulty)
                .param("dueAt", toTimestamp(dueAt))
                .param("lastReviewAt", toTimestamp(lastReviewAt))
                .param("reps", reps)
                .param("lapses", lapses)
                .update();
    }

    public int countDue(UUID userId, Instant now) {
        Integer count = jdbc.sql("""
                        select count(*) from review_cards
                        where user_id = :userId and due_at <= :now
                        """)
                .param("userId", userId)
                .param("now", toTimestamp(now))
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }

    public Optional<Instant> nextDueAt(UUID userId, Instant now) {
        List<Instant> values = jdbc.sql("""
                        select min(due_at) from review_cards
                        where user_id = :userId and due_at > :now
                        """)
                .param("userId", userId)
                .param("now", toTimestamp(now))
                .query((rs, rowNum) -> {
                    Timestamp timestamp = rs.getTimestamp(1);
                    return timestamp == null ? null : timestamp.toInstant();
                })
                .list();
        return values.stream().filter(java.util.Objects::nonNull).findFirst();
    }

    public List<DueReviewCard> findAllForUser(UUID userId) {
        return jdbc.sql("""
                        select c.id as card_id, c.question_id, c.due_at,
                            q.prompt, q.options, q.source_title, q.source_url, q.article_id
                        from review_cards c
                        join article_questions q on q.id = c.question_id
                        where c.user_id = :userId
                        order by c.due_at asc, c.id asc
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> new DueReviewCard(
                        rs.getLong("card_id"),
                        rs.getLong("question_id"),
                        rs.getString("prompt"),
                        readOptions(rs.getString("options")),
                        rs.getString("source_title"),
                        rs.getString("source_url"),
                        rs.getObject("article_id") == null ? null : rs.getLong("article_id"),
                        rs.getTimestamp("due_at").toInstant()))
                .list();
    }

    public List<DueReviewCard> findDue(UUID userId, Instant now, int limit) {
        return jdbc.sql("""
                        select c.id as card_id, c.question_id, c.due_at,
                            q.prompt, q.options, q.source_title, q.source_url, q.article_id
                        from review_cards c
                        join article_questions q on q.id = c.question_id
                        where c.user_id = :userId and c.due_at <= :now
                        order by c.due_at asc, c.id asc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("now", toTimestamp(now))
                .param("limit", limit)
                .query((rs, rowNum) -> new DueReviewCard(
                        rs.getLong("card_id"),
                        rs.getLong("question_id"),
                        rs.getString("prompt"),
                        readOptions(rs.getString("options")),
                        rs.getString("source_title"),
                        rs.getString("source_url"),
                        rs.getObject("article_id") == null ? null : rs.getLong("article_id"),
                        rs.getTimestamp("due_at").toInstant()))
                .list();
    }

    private ReviewCardState mapCard(ResultSet rs) throws SQLException {
        Timestamp due = rs.getTimestamp("due_at");
        Timestamp lastReview = rs.getTimestamp("last_review_at");
        return new ReviewCardState(
                rs.getLong("id"),
                rs.getObject("user_id", UUID.class),
                rs.getLong("question_id"),
                State.valueOf(rs.getString("state")),
                rs.getObject("step") == null ? null : rs.getInt("step"),
                rs.getObject("stability") == null ? null : rs.getDouble("stability"),
                rs.getObject("difficulty") == null ? null : rs.getDouble("difficulty"),
                due == null ? null : due.toInstant(),
                lastReview == null ? null : lastReview.toInstant(),
                rs.getInt("reps"),
                rs.getInt("lapses"));
    }

    private List<String> readOptions(String value) {
        try {
            return objectMapper.readValue(value, OPTIONS_TYPE);
        } catch (Exception ex) {
            throw new IllegalStateException("Could not read question options", ex);
        }
    }

    private Timestamp toTimestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
}
