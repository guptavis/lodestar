package com.lodestar.popular;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PopularApiTest extends PostgresTestBase {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    HackerNewsService service;

    @Test
    void returnsPopularItems() throws Exception {
        when(service.popular()).thenReturn(List.of(
                new PopularItem(100L, "A great article", "https://example.com/post",
                        120, 45, "example.com", Instant.ofEpochSecond(1600000000))));

        mvc.perform(get("/api/popular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].articleId").value(100))
                .andExpect(jsonPath("$[0].title").value("A great article"))
                .andExpect(jsonPath("$[0].score").value(120))
                .andExpect(jsonPath("$[0].comments").value(45))
                .andExpect(jsonPath("$[0].domain").value("example.com"));
    }
}
