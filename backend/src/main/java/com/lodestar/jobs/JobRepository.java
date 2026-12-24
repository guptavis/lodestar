package com.lodestar.jobs;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Repository
public class JobRepository {

    private static final RowMapper<Job> MAPPER = (rs, rowNum) -> new Job(
            rs.getLong("id"),
            rs.getString("type"),
            rs.getString("payload"),
            rs.getString("status"),
            rs.getInt("attempts"),
            rs.getTimestamp("run_at").toInstant(),
            rs.getTimestamp("locked_at") == null ? null : rs.getTimestamp("locked_at").toInstant(),
            rs.getString("locked_by"),
            rs.getString("last_error"),
            rs.getTimestamp("created_at").toInstant());

    private final JdbcClient jdbc;

    public JobRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Job enqueue(String type, String payloadJson) {
        return enqueueAt(type, payloadJson, Instant.now());
    }

    public Job enqueueAt(String type, String payloadJson, Instant runAt) {
        long id = jdbc.sql("""
                        insert into jobs (type, payload, run_at)
                        values (:type, cast(:payload as jsonb), :runAt)
                        returning id
                        """)
                .param("type", type)
                .param("payload", payloadJson)
                .param("runAt", Timestamp.from(runAt))
                .query(Long.class)
                .single();
        return findById(id).orElseThrow();
    }

    public int reschedulePending(String type, String payloadJson, Instant runAt) {
        return jdbc.sql("""
                        update jobs set run_at = :runAt
                        where status = 'pending' and type = :type
                            and payload = cast(:payload as jsonb)
                        """)
                .param("type", type)
                .param("payload", payloadJson)
                .param("runAt", Timestamp.from(runAt))
                .update();
    }

    @Transactional
    public Optional<Job> claim(String workerId) {
        Optional<Job> pending = jdbc.sql("""
                        select * from jobs
                        where status = 'pending' and run_at <= now()
                        order by run_at, id
                        limit 1
                        for update skip locked
                        """)
                .query(MAPPER)
                .list()
                .stream()
                .findFirst();
        if (pending.isEmpty()) {
            return Optional.empty();
        }
        Job job = pending.get();
        Instant now = Instant.now();
        jdbc.sql("""
                        update jobs set status = 'running', locked_at = :now,
                            locked_by = :worker, attempts = attempts + 1
                        where id = :id
                        """)
                .param("now", Timestamp.from(now))
                .param("worker", workerId)
                .param("id", job.id())
                .update();
        return Optional.of(new Job(
                job.id(), job.type(), job.payload(), "running", job.attempts() + 1,
                job.runAt(), now, workerId, job.lastError(), job.createdAt()));
    }

    public int complete(Job job) {
        return jdbc.sql("""
                        update jobs set status = 'done', locked_at = null,
                            locked_by = null, last_error = null
                        where id = :id and status = 'running'
                            and locked_by = :worker and attempts = :attempts
                        """)
                .param("id", job.id())
                .param("worker", job.lockedBy())
                .param("attempts", job.attempts())
                .update();
    }

    public int fail(Job job, String error, int maxAttempts, Duration baseBackoff) {
        boolean exhausted = job.attempts() >= maxAttempts;
        long delaySeconds = (long) (baseBackoff.toSeconds()
                * Math.pow(2, Math.max(0, job.attempts() - 1)));
        return jdbc.sql("""
                        update jobs set status = :status, run_at = :runAt,
                            locked_at = null, locked_by = null, last_error = :error
                        where id = :id and status = 'running'
                            and locked_by = :worker and attempts = :attempts
                        """)
                .param("status", exhausted ? "failed" : "pending")
                .param("runAt", Timestamp.from(Instant.now().plusSeconds(delaySeconds)))
                .param("error", error)
                .param("id", job.id())
                .param("worker", job.lockedBy())
                .param("attempts", job.attempts())
                .update();
    }

    public int releaseStale(Duration olderThan) {
        return jdbc.sql("""
                        update jobs set status = 'pending', locked_at = null,
                            locked_by = null, run_at = now(),
                            last_error = 'worker timeout'
                        where status = 'running' and locked_at < :cutoff
                        """)
                .param("cutoff", Timestamp.from(Instant.now().minus(olderThan)))
                .update();
    }

    public int deleteFinishedBefore(Instant cutoff) {
        return jdbc.sql("""
                        delete from jobs
                        where status in ('done', 'failed') and created_at < :cutoff
                        """)
                .param("cutoff", Timestamp.from(cutoff))
                .update();
    }

    public boolean existsPending(String type, String payloadJson) {
        Integer count = jdbc.sql("""
                        select count(*) from jobs
                        where status = 'pending' and type = :type
                            and payload = cast(:payload as jsonb)
                        """)
                .param("type", type)
                .param("payload", payloadJson)
                .query(Integer.class)
                .single();
        return count != null && count > 0;
    }

    public boolean existsActive(String type, String payloadJson) {
        Integer count = jdbc.sql("""
                        select count(*) from jobs
                        where status in ('pending', 'running') and type = :type
                            and payload = cast(:payload as jsonb)
                        """)
                .param("type", type)
                .param("payload", payloadJson)
                .query(Integer.class)
                .single();
        return count != null && count > 0;
    }

    public Optional<Job> findById(long id) {
        return jdbc.sql("select * from jobs where id = :id")
                .param("id", id)
                .query(MAPPER)
                .list()
                .stream()
                .findFirst();
    }
}
