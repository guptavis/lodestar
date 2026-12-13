package com.lodestar.ranking;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lodestar.jobs.Job;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExtractInterestTermsJobHandlerTest {

    private final InterestExtractionService extraction = mock(InterestExtractionService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ExtractInterestTermsJobHandler handler =
            new ExtractInterestTermsJobHandler(extraction, objectMapper);

    @Test
    void typeIsExtractInterestTerms() {
        assertThat(handler.type()).isEqualTo("extract_interest_terms");
    }

    @Test
    void parsesPayloadAndDelegatesToExtraction() {
        UUID userId = UUID.randomUUID();
        Job job = job("{\"userId\":\"" + userId + "\",\"articleId\":42,\"action\":\"like\"}");

        handler.handle(job);

        verify(extraction).extract(userId, 42L, "like");
    }

    @Test
    void rejectsAPayloadMissingArticleId() {
        Job job = job("{\"userId\":\"" + UUID.randomUUID() + "\",\"action\":\"like\"}");

        assertThatThrownBy(() -> handler.handle(job))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("missing");
    }

    private Job job(String payload) {
        Job job = mock(Job.class);
        when(job.payload()).thenReturn(payload);
        return job;
    }
}
