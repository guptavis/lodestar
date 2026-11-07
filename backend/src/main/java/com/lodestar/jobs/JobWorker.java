package com.lodestar.jobs;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.lang.management.ManagementFactory;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

@Component
@ConditionalOnProperty(name = "app.jobs.worker-enabled", havingValue = "true", matchIfMissing = true)
public class JobWorker {

    static final int MAX_ATTEMPTS = 5;
    private static final Logger log = LoggerFactory.getLogger(JobWorker.class);
    private static final int JOBS_PER_TICK = 4;

    private final JobRepository jobs;
    private final JobHandlerRegistry registry;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore inFlight = new Semaphore(JOBS_PER_TICK);
    private final String workerId = ManagementFactory.getRuntimeMXBean().getName()
            + "-" + UUID.randomUUID();

    public JobWorker(JobRepository jobs, JobHandlerRegistry registry) {
        this.jobs = jobs;
        this.registry = registry;
    }

    @Scheduled(fixedDelayString = "${app.jobs.poll-interval-ms:5000}")
    public void poll() {
        for (int i = 0; i < JOBS_PER_TICK; i++) {
            if (!inFlight.tryAcquire()) {
                return;
            }
            boolean submitted = false;
            Optional<Job> claimed = Optional.empty();
            try {
                claimed = jobs.claim(workerId);
                if (claimed.isEmpty()) {
                    return;
                }
                Job job = claimed.get();
                executor.submit(() -> {
                    try {
                        run(job);
                    } finally {
                        inFlight.release();
                    }
                });
                submitted = true;
            } catch (RuntimeException ex) {
                log.warn("Failed to dispatch job: {}", ex.getMessage(), ex);
                claimed.ifPresent(job -> releaseAfterDispatchFailure(job, ex));
                return;
            } finally {
                if (!submitted) {
                    inFlight.release();
                }
            }
        }
    }

    private void releaseAfterDispatchFailure(Job job, RuntimeException cause) {
        String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
        try {
            if (jobs.fail(job, truncate(message), MAX_ATTEMPTS, Duration.ofSeconds(5)) == 0) {
                log.warn("Ignoring stale dispatch failure for job {} on attempt {}",
                        job.id(), job.attempts());
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to release job {} after dispatch failure; it will be recovered as stale",
                    job.id(), ex);
        }
    }

    @PreDestroy
    public void close() {
        executor.close();
    }

    @Scheduled(fixedDelayString = "${app.jobs.stale-check-interval-ms:60000}")
    public void releaseStale() {
        int released = jobs.releaseStale(Duration.ofMinutes(15));
        if (released > 0) {
            log.warn("Released {} stale running jobs", released);
        }
    }

    public void run(Job job) {
        try {
            registry.get(job.type()).handle(job);
            if (jobs.complete(job) == 0) {
                log.warn("Ignoring stale completion for job {} on attempt {}",
                        job.id(), job.attempts());
            }
        } catch (RuntimeException ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            log.warn("Job {} of type {} failed on attempt {}: {}",
                    job.id(), job.type(), job.attempts(), message);
            if (jobs.fail(job, truncate(message), MAX_ATTEMPTS, Duration.ofSeconds(5)) == 0) {
                log.warn("Ignoring stale failure for job {} on attempt {}",
                        job.id(), job.attempts());
            }
        }
    }

    private String truncate(String value) {
        return value.length() <= 1000 ? value : value.substring(0, 1000);
    }
}
