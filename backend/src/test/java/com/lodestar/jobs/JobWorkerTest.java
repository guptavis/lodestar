package com.lodestar.jobs;

import com.lodestar.support.PostgresTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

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
}
