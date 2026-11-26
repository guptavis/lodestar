package com.lodestar.schedule;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class FeedPollSchedulerTest extends PostgresTestBase {

    @Autowired
    FeedPollScheduler scheduler;

    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from subscriptions").update();
        jdbc.sql("delete from articles").update();
        jdbc.sql("delete from feeds").update();
    }

    @Test
    void doesNotReenqueueWhilePollJobIsRunning() throws Exception {
        long feedId = jdbc.sql("""
                        insert into feeds (feed_url, title) values ('https://poll.example/feed', 'P')
                        returning id
                        """)
                .query(Long.class).single();

        assertThat(scheduler.enqueueDueFeeds()).isEqualTo(1);

        jdbc.sql("update jobs set status = 'running' where type = 'poll_feed'")
                .update();

        assertThat(scheduler.enqueueDueFeeds()).isZero();

        String payload = objectMapper.writeValueAsString(Map.of("feedId", feedId));
        Integer jobs = jdbc.sql("""
                        select count(*) from jobs
                        where type = 'poll_feed'
                            and payload = cast(:payload as jsonb)
                        """)
                .param("payload", payload)
                .query(Integer.class).single();
        assertThat(jobs).isEqualTo(1);
    }
}
