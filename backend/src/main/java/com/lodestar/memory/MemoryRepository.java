package com.lodestar.memory;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class MemoryRepository {

    private static final RowMapper<MemoryItem> ITEM_MAPPER = (rs, rowNum) -> new MemoryItem(
            rs.getLong("id"),
            rs.getObject("user_id", UUID.class),
            MemoryCategory.from(rs.getString("category")),
            rs.getString("content"),
            MemorySource.from(rs.getString("source")),
            rs.getDouble("confidence"),
            rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("updated_at").toInstant(),
            rs.getTimestamp("last_reinforced_at") == null
                    ? null
                    : rs.getTimestamp("last_reinforced_at").toInstant());

    private final JdbcClient jdbc;

    public MemoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public MemorySettings findSettings(UUID userId) {
        return jdbc.sql("""
                        select enabled, learn_from_feedback, learn_from_reading,
                            learn_from_chat, learn_from_review, weekly_reflection
                        from user_memory_settings
                        where user_id = :userId
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> new MemorySettings(
                        rs.getBoolean("enabled"),
                        rs.getBoolean("learn_from_feedback"),
                        rs.getBoolean("learn_from_reading"),
                        rs.getBoolean("learn_from_chat"),
                        rs.getBoolean("learn_from_review"),
                        rs.getBoolean("weekly_reflection")))
                .optional()
                .orElseGet(MemorySettings::defaults);
    }

    public MemorySettings upsertSettings(UUID userId, MemorySettings settings) {
        return jdbc.sql("""
                        insert into user_memory_settings (
                            user_id, enabled, learn_from_feedback, learn_from_reading,
                            learn_from_chat, learn_from_review, weekly_reflection
                        )
                        values (
                            :userId, :enabled, :feedback, :reading,
                            :chat, :review, :weekly
                        )
                        on conflict (user_id) do update set
                            enabled = excluded.enabled,
                            learn_from_feedback = excluded.learn_from_feedback,
                            learn_from_reading = excluded.learn_from_reading,
                            learn_from_chat = excluded.learn_from_chat,
                            learn_from_review = excluded.learn_from_review,
                            weekly_reflection = excluded.weekly_reflection,
                            updated_at = now()
                        returning enabled, learn_from_feedback, learn_from_reading,
                            learn_from_chat, learn_from_review, weekly_reflection
                        """)
                .param("userId", userId)
                .param("enabled", settings.enabled())
                .param("feedback", settings.learnFromFeedback())
                .param("reading", settings.learnFromReading())
                .param("chat", settings.learnFromChat())
                .param("review", settings.learnFromReview())
                .param("weekly", settings.weeklyReflection())
                .query((rs, rowNum) -> new MemorySettings(
                        rs.getBoolean("enabled"),
                        rs.getBoolean("learn_from_feedback"),
                        rs.getBoolean("learn_from_reading"),
                        rs.getBoolean("learn_from_chat"),
                        rs.getBoolean("learn_from_review"),
                        rs.getBoolean("weekly_reflection")))
                .single();
    }

    public List<MemoryItem> findItems(UUID userId) {
        return jdbc.sql("""
                        select * from user_memories
                        where user_id = :userId
                        order by case source when 'manual' then 0 else 1 end,
                            updated_at desc, id desc
                        """)
                .param("userId", userId)
                .query(ITEM_MAPPER)
                .list();
    }

    public Optional<MemoryItem> findItem(UUID userId, long id) {
        return jdbc.sql("""
                        select * from user_memories
                        where user_id = :userId and id = :id
                        """)
                .param("userId", userId)
                .param("id", id)
                .query(ITEM_MAPPER)
                .optional();
    }

    public MemoryItem insertItem(UUID userId, MemoryCategory category, String content,
                                 MemorySource source, double confidence) {
        return jdbc.sql("""
                        insert into user_memories (user_id, category, content, source, confidence)
                        values (:userId, :category, :content, :source, :confidence)
                        returning *
                        """)
                .param("userId", userId)
                .param("category", category.value())
                .param("content", content)
                .param("source", source.value())
                .param("confidence", confidence)
                .query(ITEM_MAPPER)
                .single();
    }

    public Optional<MemoryItem> updateItem(UUID userId, long id,
                                           MemoryCategory category, String content) {
        return jdbc.sql("""
                        update user_memories set category = :category, content = :content,
                            updated_at = now()
                        where user_id = :userId and id = :id
                        returning *
                        """)
                .param("userId", userId)
                .param("id", id)
                .param("category", category.value())
                .param("content", content)
                .query(ITEM_MAPPER)
                .optional();
    }

    public int deleteItem(UUID userId, long id) {
        return jdbc.sql("""
                        delete from user_memories where user_id = :userId and id = :id
                        """)
                .param("userId", userId)
                .param("id", id)
                .update();
    }

    public int deleteAll(UUID userId) {
        return jdbc.sql("delete from user_memories where user_id = :userId")
                .param("userId", userId)
                .update();
    }

    public int reinforce(UUID userId, long id, MemorySource source, double confidence) {
        return jdbc.sql("""
                        update user_memories set
                            source = :source,
                            confidence = greatest(confidence, :confidence),
                            updated_at = now(),
                            last_reinforced_at = now()
                        where user_id = :userId and id = :id
                        """)
                .param("userId", userId)
                .param("id", id)
                .param("source", source.value())
                .param("confidence", confidence)
                .update();
    }

    public int prune(UUID userId, int maxItems) {
        return jdbc.sql("""
                        delete from user_memories
                        where user_id = :userId
                          and id not in (
                              select id from user_memories
                              where user_id = :userId
                              order by case source when 'manual' then 0 else 1 end,
                                  confidence desc, updated_at desc, id desc
                              limit :maxItems
                          )
                        """)
                .param("userId", userId)
                .param("maxItems", maxItems)
                .update();
    }

    public Instant databaseNow() {
        return jdbc.sql("select now()::timestamptz as now")
                .query((rs, rowNum) -> rs.getTimestamp("now").toInstant())
                .single();
    }

    public Instant markDirty(UUID userId) {
        return jdbc.sql("""
                        insert into user_memory_state (
                            user_id, dirty, first_event_at, last_event_at, updated_at
                        )
                        values (:userId, true, now(), now(), now())
                        on conflict (user_id) do update set
                            dirty = true,
                            first_event_at = coalesce(
                                user_memory_state.first_event_at,
                                excluded.first_event_at),
                            last_event_at = excluded.last_event_at,
                            updated_at = now()
                        returning first_event_at
                        """)
                .param("userId", userId)
                .query(Timestamp.class)
                .single()
                .toInstant();
    }

    public Optional<Instant> findLastConsolidatedAt(UUID userId) {
        return jdbc.sql("""
                        select last_consolidated_at from user_memory_state
                        where user_id = :userId
                        """)
                .param("userId", userId)
                .query((rs, rowNum) -> {
                    Timestamp value = rs.getTimestamp("last_consolidated_at");
                    return value == null ? null : value.toInstant();
                })
                .optional()
                .flatMap(Optional::ofNullable);
    }

    public void markConsolidated(UUID userId, Instant startedAt) {
        jdbc.sql("""
                        insert into user_memory_state (
                            user_id, dirty, last_consolidated_at, updated_at
                        )
                        values (:userId, false, :startedAt, now())
                        on conflict (user_id) do update set
                            dirty = (
                                user_memory_state.last_event_at is not null
                                and user_memory_state.last_event_at > :startedAt
                            ),
                            first_event_at = case
                                when user_memory_state.last_event_at > :startedAt
                                then user_memory_state.last_event_at
                                else null
                            end,
                            last_consolidated_at = :startedAt,
                            updated_at = now()
                        """)
                .param("userId", userId)
                .param("startedAt", Timestamp.from(startedAt))
                .update();
    }

    public List<UUID> findDirtyUserIds() {
        return jdbc.sql("""
                        select user_id from user_memory_state
                        where dirty = true
                        order by updated_at, user_id
                        """)
                .query(UUID.class)
                .list();
    }

    public List<String> feedbackSignals(UUID userId, Instant since, int limit) {
        return jdbc.sql("""
                        select case when fb.action = 'like' then 'Liked: ' else 'Disliked: ' end
                            || coalesce(a.title, '') || ' — '
                            || coalesce(a.ai_summary, a.summary, '') as text
                        from feedback fb
                        join articles a on a.id = fb.article_id
                        where fb.user_id = :userId
                          and fb.action in ('like', 'dislike')
                          and fb.updated_at > :since
                        order by fb.updated_at desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("since", Timestamp.from(since))
                .param("limit", limit)
                .query(String.class)
                .list();
    }

    public List<String> readingSignals(UUID userId, Instant since, int limit) {
        return jdbc.sql("""
                        select 'Read: ' || coalesce(a.title, '') || ' — '
                            || coalesce(a.detailed_summary, a.ai_summary, a.summary, '') as text
                        from article_reading r
                        join articles a on a.id = r.article_id
                        where r.user_id = :userId
                          and r.last_read_at > :since
                        order by r.last_read_at desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("since", Timestamp.from(since))
                .param("limit", limit)
                .query(String.class)
                .list();
    }

    public List<String> chatSignals(UUID userId, Instant since, int limit) {
        return jdbc.sql("""
                        select 'Discussion about ' || coalesce(a.title, '') || ' — '
                            || coalesce(m.content, '') as text
                        from article_chat_messages m
                        left join articles a on a.id = m.article_id
                        where m.user_id = :userId
                          and m.role = 'user'
                          and m.created_at > :since
                        order by m.created_at desc, m.id desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("since", Timestamp.from(since))
                .param("limit", limit)
                .query(String.class)
                .list();
    }

    public List<String> reviewSignals(UUID userId, Instant since, int limit) {
        return jdbc.sql("""
                        select 'Recall answer on ' || coalesce(a.title, '')
                            || ': ' || coalesce(q.prompt, '')
                            || ' (' || case when l.correct then 'correct' else 'missed' end
                            || ')' as text
                        from review_logs l
                        join article_questions q on q.id = l.question_id
                        left join articles a on a.id = q.article_id
                        where l.user_id = :userId
                          and l.reviewed_at > :since
                        order by l.reviewed_at desc, l.id desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("since", Timestamp.from(since))
                .param("limit", limit)
                .query(String.class)
                .list();
    }

    public List<String> practiceSignals(UUID userId, Instant since, int limit) {
        return jdbc.sql("""
                        select 'Recall practice on ' || coalesce(a.title, '')
                            || ': ' || coalesce(q.prompt, '')
                            || ' (' || case when p.correct then 'correct' else 'missed' end
                            || ')' as text
                        from practice_attempts p
                        join article_questions q on q.id = p.question_id
                        left join articles a on a.id = q.article_id
                        where p.user_id = :userId
                          and p.practiced_at > :since
                        order by p.practiced_at desc, p.id desc
                        limit :limit
                        """)
                .param("userId", userId)
                .param("since", Timestamp.from(since))
                .param("limit", limit)
                .query(String.class)
                .list();
    }
}
