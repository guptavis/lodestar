package com.lodestar.auth;

import com.lodestar.support.FakeEmbeddingClient;
import com.lodestar.support.PostgresTestBase;
import org.assertj.core.data.Offset;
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

    @Test
    void updateProfileIncrementsVersionAtomically() {
        User user = users.upsert(UUID.randomUUID(), "google", UUID.randomUUID().toString(),
                "profile@example.com", "Profile");

        assertThat(users.updateProfile(user.id(), "distributed systems")).contains(2);
        assertThat(users.updateProfile(user.id(), "distributed systems and Java internals"))
                .contains(3);

        User updated = users.findById(user.id()).orElseThrow();
        assertThat(updated.profileVersion()).isEqualTo(3);
        assertThat(updated.interestProfile()).isEqualTo("distributed systems and Java internals");
    }

    @Test
    void updateProfileReturnsEmptyForUnknownUser() {
        assertThat(users.updateProfile(UUID.randomUUID(), "distributed systems")).isEmpty();
    }

    @Test
    void storesAndReadsProfileAndTasteVectors() {
        User user = users.upsert(UUID.randomUUID(), "google", UUID.randomUUID().toString(),
                "vectors@example.com", "Vectors");
        float[] profile = FakeEmbeddingClient.vector("distributed systems");
        float[] taste = FakeEmbeddingClient.vector("Java internals");

        users.updateVectors(user.id(), profile, taste);

        assertThat(users.findProfileEmbedding(user.id())).hasValueSatisfying(vector -> {
            assertThat(vector).hasSize(768);
            assertThat(vector[0]).isCloseTo(profile[0], Offset.offset(1e-6f));
        });
        assertThat(users.findTasteVector(user.id())).hasValueSatisfying(vector -> {
            assertThat(vector).hasSize(768);
            assertThat(vector[0]).isCloseTo(taste[0], Offset.offset(1e-6f));
        });
    }
}
