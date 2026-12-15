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

class SynthesizeInterestThemesJobHandlerTest {

    private final InterestThemeService service = mock(InterestThemeService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SynthesizeInterestThemesJobHandler handler =
            new SynthesizeInterestThemesJobHandler(service, objectMapper);

    @Test
    void typeIsSynthesizeInterestThemes() {
        assertThat(handler.type()).isEqualTo("synthesize_interest_themes");
    }

    @Test
    void parsesPayloadAndDelegates() {
        UUID userId = UUID.randomUUID();
        Job job = mock(Job.class);
        when(job.payload()).thenReturn("{\"userId\":\"" + userId + "\"}");

        handler.handle(job);

        verify(service).synthesize(userId);
    }

    @Test
    void rejectsAPayloadMissingUserId() {
        Job job = mock(Job.class);
        when(job.payload()).thenReturn("{}");

        assertThatThrownBy(() -> handler.handle(job))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("missing");
    }
}
