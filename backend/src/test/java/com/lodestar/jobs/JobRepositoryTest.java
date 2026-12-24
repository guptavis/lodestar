package com.lodestar.jobs;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

class JobRepositoryTest extends PostgresTestBase {

    @Autowired
    JobRepository jobs;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void clearJobs() {
        jdbc.sql("delete from jobs").update();
    }

    @Test
    void claimsEachPendingJobExactlyOnce() throws Exception {
        Job first = jobs.enqueue("claim-test", "{\"n\":1}");
        Job second = jobs.enqueue("claim-test", "{\"n\":2}");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<Optional<Job>> claim = () -> {
            start.await();
            return jobs.claim("worker-" + UUID.randomUUID());
        };
        Future<Optional<Job>> a = pool.submit(claim);
        Future<Optional<Job>> b = pool.submit(claim);
        start.countDown();

        Set<Long> claimed = Set.of(
                a.get().orElseThrow().id(),
                b.get().orElseThrow().id());
        assertThat(claimed).containsExactlyInAnyOrder(first.id(), second.id());
        pool.shutdown();
    }

    @Test
    void retriesWithBackoffThenMarksFailed() {
        Job job = jobs.enqueue("retry-test", "{}");
        Job firstAttempt = jobs.claim("w").orElseThrow();
        assertThat(firstAttempt.attempts()).isEqualTo(1);

        jobs.fail(firstAttempt, "boom", 2, Duration.ofSeconds(1));
        Job pending = jobs.findById(job.id()).orElseThrow();
        assertThat(pending.status()).isEqualTo("pending");

        jdbc.sql("update jobs set run_at = now() where id = :id")
                .param("id", job.id()).update();
        Job secondAttempt = jobs.claim("w").orElseThrow();
        assertThat(secondAttempt.attempts()).isEqualTo(2);

        jobs.fail(secondAttempt, "boom again", 2, Duration.ofSeconds(1));
        Job failed = jobs.findById(job.id()).orElseThrow();
        assertThat(failed.status()).isEqualTo("failed");
        assertThat(failed.lastError()).contains("boom again");
    }

    @Test
    void releasesStaleRunningJobs() {
        Job job = jobs.enqueue("stale-test", "{}");
        jobs.claim("dead-worker").orElseThrow();
        jdbc.sql("update jobs set locked_at = now() - interval '20 minutes' where id = :id")
                .param("id", job.id()).update();

        int released = jobs.releaseStale(Duration.ofMinutes(15));

        assertThat(released).isGreaterThanOrEqualTo(1);
        assertThat(jobs.findById(job.id()).orElseThrow().status()).isEqualTo("pending");
    }

    @Test
    void detectsPendingAndRunningJobsWithMatchingPayload() {
        assertThat(jobs.existsActive("active-test", "{\"a\":1}")).isFalse();

        jobs.enqueue("active-test", "{\"a\":1}");
        assertThat(jobs.existsActive("active-test", "{\"a\":1}")).isTrue();
        assertThat(jobs.existsActive("active-test", "{\"a\":2}")).isFalse();
        assertThat(jobs.existsActive("other-test", "{\"a\":1}")).isFalse();

        jobs.claim("active-worker").orElseThrow();
        assertThat(jobs.existsActive("active-test", "{\"a\":1}")).isTrue();
    }

    @Test
    void schedulesDelayedJobsAndReschedulesPendingOnes() {
        Job delayed = jobs.enqueueAt(
                "delayed-test", "{\"id\":1}", Instant.now().plusSeconds(3600));
        assertThat(delayed.runAt()).isAfter(Instant.now().plusSeconds(3500));
        assertThat(jobs.claim("worker")).isEmpty();

        assertThat(jobs.reschedulePending(
                "delayed-test", "{\"id\":1}", Instant.now().minusSeconds(1))).isEqualTo(1);
        Job claimed = jobs.claim("worker").orElseThrow();
        assertThat(claimed.id()).isEqualTo(delayed.id());
    }

    @Test
    void ignoresLateCompletionAndFailureFromWorkerAfterStaleRelease() {
        Job enqueued = jobs.enqueue("fence-test", "{}");
        Job original = jobs.claim("slow-worker").orElseThrow();
        jdbc.sql("update jobs set locked_at = now() - interval '20 minutes' where id = :id")
                .param("id", enqueued.id()).update();
        assertThat(jobs.releaseStale(Duration.ofMinutes(15))).isGreaterThanOrEqualTo(1);

        Job reclaimed = jobs.claim("fast-worker").orElseThrow();
        assertThat(reclaimed.id()).isEqualTo(enqueued.id());
        assertThat(reclaimed.attempts()).isEqualTo(2);

        assertThat(jobs.complete(original)).isZero();
        Job afterLateComplete = jobs.findById(enqueued.id()).orElseThrow();
        assertThat(afterLateComplete.status()).isEqualTo("running");
        assertThat(afterLateComplete.lockedBy()).isEqualTo("fast-worker");
        assertThat(afterLateComplete.attempts()).isEqualTo(2);
        assertThat(afterLateComplete.lastError()).isEqualTo("worker timeout");

        assertThat(jobs.fail(original, "late failure", 5, Duration.ofSeconds(1))).isZero();
        Job afterLateFail = jobs.findById(enqueued.id()).orElseThrow();
        assertThat(afterLateFail.status()).isEqualTo("running");
        assertThat(afterLateFail.lockedBy()).isEqualTo("fast-worker");
        assertThat(afterLateFail.attempts()).isEqualTo(2);
        assertThat(afterLateFail.lastError()).isEqualTo("worker timeout");

        assertThat(jobs.complete(reclaimed)).isOne();
        assertThat(jobs.findById(enqueued.id()).orElseThrow().status()).isEqualTo("done");
    }
}
