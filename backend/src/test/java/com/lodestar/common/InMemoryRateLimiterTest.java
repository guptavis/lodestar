package com.lodestar.common;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class InMemoryRateLimiterTest {

    @Test
    void enforcesTheLimitPerKey() {
        InMemoryRateLimiter limiter = new InMemoryRateLimiter();

        assertThatCode(() -> limiter.check("a", 2, Duration.ofHours(1)))
                .doesNotThrowAnyException();
        assertThatCode(() -> limiter.check("a", 2, Duration.ofHours(1)))
                .doesNotThrowAnyException();
        assertThatCode(() -> limiter.check("b", 2, Duration.ofHours(1)))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> limiter.check("a", 2, Duration.ofHours(1)))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.status())
                                .isEqualTo(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS));
    }
}
