package com.lodestar.memory;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.feed.FeedRepository;
import com.lodestar.feed.SubscriptionRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemoryApiTest extends PostgresTestBase {

    private static final String ALL_ENABLED = """
            {"enabled":true,"learnFromFeedback":true,"learnFromReading":true,
             "learnFromChat":true,"learnFromReview":true,"weeklyReflection":true}
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserRepository users;

    @Autowired
    FeedRepository feeds;

    @Autowired
    SubscriptionRepository subscriptions;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from feedback").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
    }

    @Test
    void returnsDefaultSettingsAndManagesItemsAndSettings() throws Exception {
        User user = newUser();

        mvc.perform(get("/api/memory")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.settings.enabled").value(true))
                .andExpect(jsonPath("$.settings.learnFromFeedback").value(true))
                .andExpect(jsonPath("$.settings.learnFromReading").value(true))
                .andExpect(jsonPath("$.settings.learnFromChat").value(true))
                .andExpect(jsonPath("$.settings.learnFromReview").value(true))
                .andExpect(jsonPath("$.settings.weeklyReflection").value(true))
                .andExpect(jsonPath("$.items.length()").value(0))
                .andExpect(jsonPath("$.lastConsolidatedAt").value((Object) null));

        mvc.perform(put("/api/memory/settings")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"enabled":false,"learnFromFeedback":true,"learnFromReading":false,
                                 "learnFromChat":true,"learnFromReview":false,"weeklyReflection":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.learnFromReading").value(false))
                .andExpect(jsonPath("$.weeklyReflection").value(false));

        MvcResult created = mvc.perform(post("/api/memory/items")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"preference","content":"  Prefers concise explanations  "}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.category").value("preference"))
                .andExpect(jsonPath("$.content").value("Prefers concise explanations"))
                .andExpect(jsonPath("$.source").value("manual"))
                .andReturn();
        long itemId = jsonId(created);

        mvc.perform(patch("/api/memory/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"goal","content":"Understand distributed consensus"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("goal"))
                .andExpect(jsonPath("$.content").value("Understand distributed consensus"));

        mvc.perform(get("/api/memory")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(itemId))
                .andExpect(jsonPath("$.items[0].content").value("Understand distributed consensus"))
                .andExpect(jsonPath("$.settings.enabled").value(false));

        mvc.perform(delete("/api/memory/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/memory")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        mvc.perform(post("/api/memory/items")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"category":"constraint","content":"Avoid crypto speculation"}
                                """))
                .andExpect(status().isCreated());
        mvc.perform(delete("/api/memory/items")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/memory")
                        .with(csrf()).with(authentication(tokenFor(user))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void validatesMemoryInputAndIsolatesUsers() throws Exception {
        User owner = newUser();
        User other = newUser();

        mvc.perform(post("/api/memory/items")
                        .with(csrf()).with(authentication(tokenFor(owner)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"preference\",\"content\":\"   \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/memory/items")
                        .with(csrf()).with(authentication(tokenFor(owner)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"unknown\",\"content\":\"Useful fact\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/memory/items")
                        .with(csrf()).with(authentication(tokenFor(owner)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"preference\",\"content\":\"" + "x".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());

        MvcResult created = mvc.perform(post("/api/memory/items")
                        .with(csrf()).with(authentication(tokenFor(owner)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"preference\",\"content\":\"Prefers examples\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        long itemId = jsonId(created);

        mvc.perform(patch("/api/memory/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(other)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"goal\",\"content\":\"Changed by another user\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/memory/items/" + itemId)
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/memory")
                        .with(csrf()).with(authentication(tokenFor(other))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void schedulesDebouncedConsolidationFromFeedback() throws Exception {
        User user = newUser();
        long articleId = articleFor(user);

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());

        assertThat(memoryJobCount(user)).isEqualTo(1);
        assertThat(jobRunAt(user)).isAfter(java.time.Instant.now().plusSeconds(600));

        mvc.perform(post("/api/items/" + articleId + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(user)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"dislike\"}"))
                .andExpect(status().isNoContent());

        assertThat(memoryJobCount(user)).isEqualTo(1);
    }

    @Test
    void skipsMemoryEventsWhenDisabledOrSourceIsDisabled() throws Exception {
        User disabled = newUser();
        long disabledArticle = articleFor(disabled);
        mvc.perform(put("/api/memory/settings")
                        .with(csrf()).with(authentication(tokenFor(disabled)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ALL_ENABLED.replace("\"enabled\":true", "\"enabled\":false")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/items/" + disabledArticle + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(disabled)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());
        assertThat(memoryJobCount(disabled)).isZero();

        User sourceOff = newUser();
        long sourceArticle = articleFor(sourceOff);
        mvc.perform(put("/api/memory/settings")
                        .with(csrf()).with(authentication(tokenFor(sourceOff)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ALL_ENABLED.replace(
                                "\"learnFromFeedback\":true", "\"learnFromFeedback\":false")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/items/" + sourceArticle + "/feedback")
                        .with(csrf()).with(authentication(tokenFor(sourceOff)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"like\"}"))
                .andExpect(status().isNoContent());
        assertThat(memoryJobCount(sourceOff)).isZero();
    }

    private User newUser() {
        return users.upsert(UUID.randomUUID(), "dev", "memory-" + UUID.randomUUID(), null, null);
    }

    private long articleFor(User user) {
        long feedId = feeds.upsert(
                "https://memory.example/" + UUID.randomUUID() + ".xml",
                null, "Memory Feed", null);
        subscriptions.subscribe(user.id(), feedId);
        return jdbc.sql("""
                        insert into articles (feed_id, guid, title, ai_summary)
                        values (:feedId, :guid, 'Caching as correctness',
                            'Caching is a correctness problem. Invalidation matters.')
                        returning id
                        """)
                .param("feedId", feedId)
                .param("guid", "memory-" + UUID.randomUUID())
                .query(Long.class)
                .single();
    }

    private int memoryJobCount(User user) {
        return jdbc.sql("""
                        select count(*) from jobs
                        where type = 'consolidate_memory'
                          and payload->>'userId' = :userId
                        """)
                .param("userId", user.id().toString())
                .query(Integer.class)
                .single();
    }

    private java.time.Instant jobRunAt(User user) {
        return jdbc.sql("""
                        select run_at from jobs
                        where type = 'consolidate_memory'
                          and payload->>'userId' = :userId
                        order by id desc limit 1
                        """)
                .param("userId", user.id().toString())
                .query(java.sql.Timestamp.class)
                .single()
                .toInstant();
    }

    private long jsonId(MvcResult result) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(result.getResponse().getContentAsString())
                .path("id").asLong();
    }

    private Authentication tokenFor(User user) {
        return new UsernamePasswordAuthenticationToken(
                user, "test", List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }
}
