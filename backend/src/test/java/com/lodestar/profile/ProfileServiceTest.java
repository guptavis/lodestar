package com.lodestar.profile;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.jobs.JobRepository;
import com.lodestar.ranking.InterestThemeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProfileServiceTest {

    static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    UserRepository users = mock(UserRepository.class);
    EmbeddingClient embeddings = mock(EmbeddingClient.class);
    JobRepository jobs = mock(JobRepository.class);
    TransactionTemplate transactions = mock(TransactionTemplate.class);
    InterestThemeRepository themes = mock(InterestThemeRepository.class);

    ProfileService service() {
        return new ProfileService(users, embeddings, jobs, new ObjectMapper(), transactions, themes);
    }

    @Test
    void saveUpdatesProfileAndQueuesJobsWithoutEmbedding() {
        when(users.findById(USER_ID)).thenReturn(Optional.of(
                new User(USER_ID, "dev", "dev-user", "dev@lodestar.local", "Dev User", null, 1)));
        when(users.updateProfile(eq(USER_ID), anyString())).thenReturn(Optional.of(1));
        when(transactions.execute(any())).thenAnswer(inv -> {
            TransactionCallback<?> callback = inv.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        });

        service().save(USER_ID, "distributed systems and Java internals");

        verify(users).updateProfile(USER_ID, "distributed systems and Java internals");
        verify(jobs).enqueue(eq("embed_profile"), anyString());
        verify(jobs).enqueue(eq("recompute_taste"), anyString());
        verify(jobs).enqueue(eq("score_user_articles"), anyString());
        verify(embeddings, never()).embed(any());
    }

    @Test
    void embedProfileEmbedsAndUpdatesVectors() {
        when(users.findById(USER_ID)).thenReturn(Optional.of(
                new User(USER_ID, "dev", "dev-user", "dev@lodestar.local", "Dev User",
                        "distributed systems and Java internals", 1)));
        when(embeddings.embed(any())).thenReturn(List.of(new float[768]));

        service().embedProfile(USER_ID);

        verify(users).updateVectors(eq(USER_ID), any(float[].class), any(float[].class));
        verify(jobs).enqueue(eq("score_user_articles"), anyString());
    }

    @Test
    void embedProfileSkipsWhenNotOnboarded() {
        when(users.findById(USER_ID)).thenReturn(Optional.of(
                new User(USER_ID, "dev", "dev-user", "dev@lodestar.local", "Dev User", null, 1)));

        service().embedProfile(USER_ID);

        verify(embeddings, never()).embed(any());
        verify(users, never()).updateVectors(any(), any(), any());
    }
}
