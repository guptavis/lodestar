package com.lodestar.profile;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.auth.User;
import com.lodestar.auth.UserRepository;
import com.lodestar.jobs.JobRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ProfileServiceTest {

    static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    UserRepository users = mock(UserRepository.class);
    JobRepository jobs = mock(JobRepository.class);
    PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);

    @Test
    void rejectsEmptyEmbeddingBatchWithoutWriting() {
        when(users.findById(USER_ID)).thenReturn(Optional.of(
                new User(USER_ID, "dev", "dev-user", "dev@lodestar.local", "Dev User", null, 1)));
        ProfileService service = new ProfileService(
                users, texts -> List.of(), jobs, new ObjectMapper(),
                new TransactionTemplate(transactions));

        assertThatThrownBy(() -> service.save(USER_ID, "distributed systems and Java internals"))
                .isInstanceOf(EmbeddingException.class);

        verify(users, never()).updateProfile(any(), anyString());
        verify(users, never()).updateVectors(any(), any(), any());
        verifyNoInteractions(jobs);
    }
}
