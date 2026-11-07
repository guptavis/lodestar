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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import(FakeEmbeddingConfig.class)
class ProfileApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    FakeEmbeddingClient embeddings;

    @BeforeEach
    void reset() {
        embeddings.reset();
        jdbc.sql("delete from jobs").update();
        jdbc.sql("""
                update users set interest_profile = null, profile_version = 1,
                    profile_embedding = null, taste_vector = null
                where provider = 'dev'
                """).update();
    }

    @Test
    void savesProfileEmbedsItAndQueuesScoring() throws Exception {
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

        Integer ready = jdbc.sql("""
                        select count(*) from users
                        where provider = 'dev' and profile_embedding is not null
                            and taste_vector is not null
                            and vector_dims(profile_embedding) = 768
                        """)
                .query(Integer.class)
                .single();
        Integer jobs = jdbc.sql("""
                        select count(*) from jobs
                        where type = 'score_user_articles'
                            and payload ->> 'userId' =
                                '00000000-0000-0000-0000-000000000001'
                        """)
                .query(Integer.class)
                .single();

        org.assertj.core.api.Assertions.assertThat(ready).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jobs).isEqualTo(1);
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
    void embedsBeforeOpeningTheTransaction() throws Exception {
        embeddings.requireNoTransaction();

        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"distributed systems and Java internals\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileVersion").value(2));
    }

    @Test
    void embeddingFailureReturnsProblemJsonWithoutPartialWrites() throws Exception {
        embeddings.failWith(new EmbeddingException("provider unavailable"));

        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"distributed systems and Java internals\"}"))
                .andExpect(status().is5xxServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        assertProfileAndJobsUntouched();
    }

    @Test
    void emptyEmbeddingBatchReturnsProblemJsonWithoutPartialWrites() throws Exception {
        embeddings.returnEmptyBatch();

        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"distributed systems and Java internals\"}"))
                .andExpect(status().is5xxServerError())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));

        assertProfileAndJobsUntouched();
    }

    private void saveProfile(String interestProfile) throws Exception {
        mvc.perform(put("/api/profile")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"interestProfile\":\"" + interestProfile + "\"}"))
                .andExpect(status().isOk());
    }

    private void assertProfileAndJobsUntouched() {
        Integer dirty = jdbc.sql("""
                        select count(*) from users
                        where provider = 'dev' and (interest_profile is not null
                            or profile_version <> 1
                            or profile_embedding is not null
                            or taste_vector is not null)
                        """)
                .query(Integer.class)
                .single();
        Integer jobs = jdbc.sql("select count(*) from jobs")
                .query(Integer.class)
                .single();

        assertThat(dirty).isZero();
        assertThat(jobs).isZero();
    }
}
