package com.lodestar.profile;

import com.lodestar.support.FakeEmbeddingClient;
import com.lodestar.support.FakeEmbeddingConfig;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeEmbeddingConfig.class)
class ProfileApiTest extends PostgresTestBase {

    static final UUID DEV_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    ProfileService profiles;

    @Autowired
    FakeEmbeddingClient embeddings;

    @BeforeEach
    void reset() {
        embeddings.reset();
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from user_interest_themes where user_id = :u")
                .param("u", DEV_USER_ID).update();
        jdbc.sql("""
                update users set interest_profile = null, profile_version = 1,
                    ranking_version = 1, profile_embedding = null, taste_vector = null
                where provider = 'dev'
                """).update();
    }

    @Test
    void savesProfileAndQueuesEmbeddingAndScoring() throws Exception {
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"interestProfile":"distributed systems and Java internals"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.onboarded").value(true))
                .andExpect(jsonPath("$.profileVersion").value(2))
                .andExpect(jsonPath("$.interestProfile")
                        .value("distributed systems and Java internals"));

        assertThat(jobCount("embed_profile")).isEqualTo(1);
        assertThat(jobCount("recompute_taste")).isEqualTo(1);
        assertThat(jobCount("score_user_articles")).isEqualTo(1);
        assertThat(vectorCount()).isZero();
        assertThat(rankingVersion()).isEqualTo(2);
    }

    @Test
    void embedProfileJobEmbedsAndStoresVectors() throws Exception {
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"distributed systems and Java internals\"}"))
                .andExpect(status().isOk());

        profiles.embedProfile(DEV_USER_ID);

        assertThat(vectorCount()).isEqualTo(1);
    }

    @Test
    void rejectsShortProfilesWithProblemJson() throws Exception {
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"short\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errors[0].field").value("interestProfile"));
    }

    @Test
    void rejectsProfilesThatAreShortAfterTrimming() throws Exception {
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"short      \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.errors[0].field").value("interestProfile"));
    }

    @Test
    void savesTrimmedProfile() throws Exception {
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"  distributed systems and Java internals  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interestProfile")
                        .value("distributed systems and Java internals"))
                .andExpect(jsonPath("$.profileVersion").value(2));
    }

    @Test
    void incrementsProfileVersionOnEachSave() throws Exception {
        saveProfile("distributed systems and Java internals");
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"distributed systems and Java internals\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileVersion").value(3));
    }

    @Test
    void clearsLearnedThemesAndQueuesRescoring() throws Exception {
        jdbc.sql("""
                        insert into user_interest_themes (user_id, liked_themes, disliked_themes, feedback_count)
                        values (:u, 'rust', 'crypto', 21)
                        """)
                .param("u", DEV_USER_ID).update();

        mvc.perform(delete("/api/profile/themes").with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(jdbc.sql("""
                        select count(*) from user_interest_themes where user_id = :u
                        """)
                .param("u", DEV_USER_ID).query(Integer.class).single()).isZero();
        assertThat(rankingVersion()).isEqualTo(2);
        assertThat(jobCount("score_user_articles")).isEqualTo(1);
    }

    private void saveProfile(String interestProfile) throws Exception {
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"" + interestProfile + "\"}"))
                .andExpect(status().isOk());
    }

    private int jobCount(String type) {
        Integer count = jdbc.sql("select count(*) from jobs where type = :type")
                .param("type", type)
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }

    private int rankingVersion() {
        return jdbc.sql("select ranking_version from users where id = :id")
                .param("id", DEV_USER_ID)
                .query(Integer.class)
                .single();
    }

    private int vectorCount() {
        Integer count = jdbc.sql("""
                        select count(*) from users
                        where provider = 'dev' and profile_embedding is not null
                            and taste_vector is not null
                            and vector_dims(profile_embedding) = 768
                        """)
                .query(Integer.class)
                .single();
        return count == null ? 0 : count;
    }
}
