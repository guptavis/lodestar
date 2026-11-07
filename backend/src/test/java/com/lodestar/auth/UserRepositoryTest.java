package com.lodestar.auth;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class UserRepositoryTest extends PostgresTestBase {

    @Autowired
    UserRepository users;

    @Test
    void upsertsByProviderIdentityWithoutDuplicating() {
        String subject = UUID.randomUUID().toString();
        User first = users.upsert(UUID.randomUUID(), "google", subject, "one@example.com", "One");
        User second = users.upsert(UUID.randomUUID(), "google", subject, "two@example.com", "Two");

        assertThat(second.id()).isEqualTo(first.id());
        assertThat(second.email()).isEqualTo("two@example.com");
        assertThat(users.findById(first.id())).isPresent();
        assertThat(users.findByProviderAndSubject("google", subject)).isPresent();
    }
}
