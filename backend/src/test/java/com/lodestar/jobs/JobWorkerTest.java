package com.lodestar.jobs;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JobWorkerTest extends PostgresTestBase {

    @Autowired
    JobRepository jobs;

    @Autowired
    JdbcClient jdbc;

    @BeforeEach
    void clearJobs() {
        jdbc.sql("delete from jobs").update();
    }

    @Test
    void executesTheHandlerAndMarksTheJobDone() throws Exception {
        AtomicReference<Job> seen = new AtomicReference<>();
        CountDownLatch handled = new CountDownLatch(1);
        JobHandler handler = new JobHandler() {
            @Override
            public String type() {
                return "worker-test";
            }

            @Override
            public void handle(Job job) {
                seen.set(job);
                handled.countDown();
            }
        };
        JobWorker worker = new JobWorker(jobs, new JobHandlerRegistry(List.of(handler)));
        Job enqueued = jobs.enqueue("worker-test", "{\"value\":1}");

        worker.poll();

        assertThat(handled.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(seen.get()).isNotNull();
        assertThat(seen.get().id()).isEqualTo(enqueued.id());

        String status = jobs.findById(enqueued.id()).orElseThrow().status();
        for (int i = 0; i < 50 && !status.equals("done"); i++) {
            Thread.sleep(20);
            status = jobs.findById(enqueued.id()).orElseThrow().status();
        }
        assertThat(status).isEqualTo("done");
        worker.close();
    }

    @Test
    void releasesPermitsWhenClaimThrows() {
        JobRepository failing = mock(JobRepository.class);
        when(failing.claim(anyString())).thenThrow(new IllegalStateException("database unavailable"));
        JobWorker worker = new JobWorker(failing, new JobHandlerRegistry(List.of()));
        try {
            for (int i = 0; i < 5; i++) {
                worker.poll();
            }
            verify(failing, times(5)).claim(anyString());
        } finally {
            worker.close();
        }
    }

    @Test
    void releasesPermitsAndRequeuesJobWhenExecutorRejectsSubmission() {
        JobRepository mocked = mock(JobRepository.class);
        Job claimed = new Job(1L, "worker-test", "{}", "running", 1,
                Instant.now(), Instant.now(), "worker-1", null, Instant.now());
        when(mocked.claim(anyString())).thenReturn(Optional.of(claimed));
        JobWorker worker = new JobWorker(mocked, new JobHandlerRegistry(List.of()));
        worker.close();

        for (int i = 0; i < 5; i++) {
            worker.poll();
        }

        verify(mocked, times(5)).claim(anyString());
        verify(mocked, times(5)).fail(eq(claimed), anyString(), anyInt(), any());
    }
}
