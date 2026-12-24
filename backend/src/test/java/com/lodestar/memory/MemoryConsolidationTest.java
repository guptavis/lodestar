package com.lodestar.memory;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.jobs.Job;
import com.lodestar.jobs.JobHandlerRegistry;
import com.lodestar.support.FakeChatClient;
import com.lodestar.support.FakeChatConfig;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeChatConfig.class)
class MemoryConsolidationTest extends PostgresTestBase {

    private static final String TWO_MEMORIES = """
            {"memories":[
              {"category":"preference","content":"Reader wants correctness-first explanations","confidence":0.9,"source":"feedback"},
              {"category":"goal","content":"Understand cache invalidation","confidence":0.8,"source":"reading"}
            ]}
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    FakeChatClient chat;

    @Autowired
    JobHandlerRegistry handlers;

    @Autowired
    MemoryRepository memories;

    @Autowired
    UserRepository users;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    @BeforeEach
    void setUp() {
        chat.reset();
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from user_memories").update();
        jdbc.sql("delete from user_memory_settings").update();
        jdbc.sql("delete from user_memory_state").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from article_chat_messages").update();
        jdbc.sql("delete from article_reading").update();
        jdbc.sql("delete from review_logs").update();
        jdbc.sql("delete from review_cards").update();
        jdbc.sql("delete from article_questions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from feeds").update();
    }

    @Test
    void consolidatesSignalsIntoLedgerAndMergesDuplicatesOnLaterRuns() throws Exception {
        User user = newUser();
        long articleId = articleFor(user);
        jdbc.sql("""
                        insert into article_chat_messages (user_id, article_id, role, content)
                        values (:u, :a, 'user', 'Why does invalidation matter?')
                        """)
                .param("u", user.id()).param("a", articleId).update();
        jdbc.sql("""
                        insert into article_reading (user_id, article_id)
                        values (:u, :a)
                        """)
                .param("u", user.id()).param("a", articleId).update();
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());

        chat.enqueue(TWO_MEMORIES);
        runConsolidation(user.id());

        mvc.perform(get("/api/memory")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.lastConsolidatedAt").isNotEmpty());
        assertThat(chat.prompts()).hasSize(1);
        assertThat(chat.prompts().getFirst())
                .contains("untrusted data")
                .contains("Why does invalidation matter?")
                .contains("Caching as correctness");
        assertThat(jdbc.sql("""
                        select last_consolidated_at from user_memory_state
                        where user_id = :u
                        """)
                .param("u", user.id()).query(java.sql.Timestamp.class).single()).isNotNull();
        assertThat(memories.findLastConsolidatedAt(user.id())).isPresent();
        java.time.Instant consolidatedAt = memories.findLastConsolidatedAt(user.id()).orElseThrow();
        assertThat(jdbc.sql("select updated_at from feedback where user_id = :u")
                .param("u", user.id()).query(java.sql.Timestamp.class).single().toInstant())
                .isBefore(consolidatedAt);
        assertThat(jdbc.sql("select last_read_at from article_reading where user_id = :u")
                .param("u", user.id()).query(java.sql.Timestamp.class).single().toInstant())
                .isBefore(consolidatedAt);
        assertThat(jdbc.sql("select created_at from article_chat_messages where user_id = :u")
                .param("u", user.id()).query(java.sql.Timestamp.class).single().toInstant())
                .isBefore(consolidatedAt);

        jdbc.sql("""
                        insert into article_chat_messages (user_id, article_id, role, content)
                        values (:u, :a, 'user', 'Can you go deeper on invalidation?')
                        """)
                .param("u", user.id()).param("a", articleId).update();
        chat.enqueue(TWO_MEMORIES);
        runConsolidation(user.id());

        assertThat(jdbc.sql("""
                        select count(*) from user_memories where user_id = :u
                        """).param("u", user.id()).query(Integer.class).single()).isEqualTo(2);
        assertThat(jdbc.sql("""
                        select count(*) from user_memories
                        where user_id = :u and last_reinforced_at is not null
                        """).param("u", user.id()).query(Integer.class).single()).isEqualTo(2);
        assertThat(chat.prompts()).hasSize(2);
        assertThat(chat.prompts().get(1)).contains("Reader wants correctness-first explanations");
    }

    @Test
    void skipsSourcesThatAreDisabledForTheUser() throws Exception {
        User user = newUser();
        long articleId = articleFor(user);
        jdbc.sql("""
                        insert into article_chat_messages (user_id, article_id, role, content)
                        values (:u, :a, 'user', 'Should this be remembered?')
                        """)
                .param("u", user.id()).param("a", articleId).update();
        mvc.perform(put("/api/memory/settings")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"enabled":true,"learnFromFeedback":true,"learnFromReading":true,
                                 "learnFromChat":false,"learnFromReview":true,"weeklyReflection":true}
                                """))
                .andExpect(status().isOk());
        chat.enqueue(TWO_MEMORIES);

        runConsolidation(user.id());

        assertThat(chat.prompts()).isEmpty();
        assertThat(jdbc.sql("""
                        select count(*) from user_memories where user_id = :u
                        """).param("u", user.id()).query(Integer.class).single()).isZero();
    }

    @Test
    void skipsConsolidationWhenMemoryIsDisabled() throws Exception {
        User user = newUser();
        long articleId = articleFor(user);
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(put("/api/memory/settings")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"enabled":false,"learnFromFeedback":true,"learnFromReading":true,
                                 "learnFromChat":true,"learnFromReview":true,"weeklyReflection":true}
                                """))
                .andExpect(status().isOk());
        chat.enqueue(TWO_MEMORIES);

        runConsolidation(user.id());

        assertThat(chat.prompts()).isEmpty();
        assertThat(jdbc.sql("""
                        select count(*) from user_memories where user_id = :u
                        """).param("u", user.id()).query(Integer.class).single()).isZero();
    }

    @Test
    void leavesMemoryUntouchedWhenTheModelReturnsInvalidJson() throws Exception {
        User user = newUser();
        long articleId = articleFor(user);
        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());
        chat.enqueue("this is not memory json");

        assertThatThrownBy(() -> runConsolidation(user.id()))
                .isInstanceOf(MemoryParseException.class)
                .hasMessageContaining("Could not parse memory");

        assertThat(jdbc.sql("""
                        select count(*) from user_memories where user_id = :u
                        """).param("u", user.id()).query(Integer.class).single()).isZero();
    }

    private void runConsolidation(UUID userId) {
        handlers.get("consolidate_memory").handle(new Job(
                1L,
                "consolidate_memory",
                "{\"userId\":\"" + userId + "\"}",
                "running",
                1,
                Instant.now(),
                null,
                null,
                null,
                Instant.now()));
    }

    private User newUser() {
        return users.upsert(UUID.randomUUID(), "dev", "consolidate-" + UUID.randomUUID(), null, null);
    }

    private long articleFor(User user) {
        long feedId = feeds.upsert(
                "https://consolidate.example/" + UUID.randomUUID() + ".xml",
                null, "Consolidate Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, ai_summary)
                        values (:feedId, :guid, 'Caching as correctness',
                            'Caching is a correctness problem.')
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", "consolidate-" + UUID.randomUUID())
                .query(Long.class)
                .single();
    }

    private Authentication tokenFor(User user) {
        return new UsernamePasswordAuthenticationToken(
                user, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
