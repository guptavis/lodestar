package com.lodestar.auth;

import com.lodestar.support.PostgresTestBase;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CsrfTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @Test
    void acceptsCookieTokenSentAsHeaderForMutations() throws Exception {
        Cookie token = fetchCsrfCookie();
        mvc.perform(post("/api/logout")
                        .cookie(token)
                        .header("X-XSRF-TOKEN", token.getValue()))
                .andExpect(status().isNoContent());
    }

    @Test
    void rejectsMutationsWithoutHeaderAsProblemJson() throws Exception {
        Cookie token = fetchCsrfCookie();
        mvc.perform(post("/api/logout").cookie(token))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"));
    }

    private Cookie fetchCsrfCookie() throws Exception {
        Cookie token = mvc.perform(get("/api/me"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie("XSRF-TOKEN");
        assertThat(token).isNotNull();
        return token;
    }
}
