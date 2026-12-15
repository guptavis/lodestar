package com.lodestar.auth;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MeApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UserService userService;

    @BeforeEach
    void resetDevUser() {
        jdbc.sql("delete from user_interest_themes where user_id in (select id from users where provider = 'dev')").update();
        jdbc.sql("""
                update users set interest_profile = null, profile_version = 1,
                    profile_embedding = null, taste_vector = null
                where provider = 'dev'
                """).update();
    }

    @Test
    void returnsTheDevUser() throws Exception {
        mvc.perform(get("/api/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("dev@lodestar.local"))
                .andExpect(jsonPath("$.onboarded").value(false))
                .andExpect(jsonPath("$.profileVersion").value(1))
                .andExpect(jsonPath("$.likedThemes").isArray())
                .andExpect(jsonPath("$.dislikedThemes").isArray());
    }

    @Test
    void returnsSynthesizedThemes() throws Exception {
        var devId = userService.devUser().id();
        jdbc.sql("""
                        insert into user_interest_themes (user_id, liked_themes, disliked_themes, feedback_count)
                        values (:u, 'databases\ndistributed systems', 'crypto', 21)
                        """)
                .param("u", devId).update();

        mvc.perform(get("/api/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.likedThemes[0]").value("databases"))
                .andExpect(jsonPath("$.likedThemes[1]").value("distributed systems"))
                .andExpect(jsonPath("$.dislikedThemes[0]").value("crypto"));
    }

    @Test
    void unknownEndpointReturnsProblemJson() throws Exception {
        mvc.perform(get("/api/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(404));
    }
}
