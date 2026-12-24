package com.lodestar.memory;

import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryDispatcherTest extends PostgresTestBase {

    @Autowired
    MemoryDispatcher dispatcher;

    @Autowired
    MemoryRepository memories;

    @Autowired
    UserRepository users;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void setUp() {
        jdbc.sql("delete from jobs").update();
        jdbc.sql("delete from user_memory_state").update();
        jdbc.sql("delete from user_memories").update();
    }

    @Test
    void enqueuesDirtyUsersWithoutDuplicatingActiveJobs() {
        User user = users.upsert(
                UUID.randomUUID(), "dev", "dispatch-" + UUID.randomUUID(), null, null);
        memories.markDirty(user.id());

        assertThat(dispatcher.dispatch()).isEqualTo(1);
        assertThat(dispatcher.dispatch()).isZero();
        assertThat(jdbc.sql("""
                        select count(*) from jobs
                        where type = 'consolidate_memory'
                          and payload->>'userId' = :u
                        """)
                .param("u", user.id().toString())
                .query(Integer.class).single()).isEqualTo(1);
    }
}
