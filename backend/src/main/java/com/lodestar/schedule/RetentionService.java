package com.lodestar.schedule;

import com.lodestar.config.AppProperties;
import com.lodestar.jobs.JobRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

@Service
public class RetentionService {

    private final JdbcClient jdbc;
    private final JobRepository jobs;
    private final AppProperties properties;

    public RetentionService(JdbcClient jdbc, JobRepository jobs, AppProperties properties) {
        this.jdbc = jdbc;
        this.jobs = jobs;
        this.properties = properties;
    }

    public record RetentionResult(int articlesDeleted, int jobsDeleted) {
    }

    @Transactional
    public RetentionResult purge() {
        int articles = jdbc.sql("""
                        delete from articles
                        where coalesce(published_at, fetched_at)
                            < now() - make_interval(days => :days)
                        """)
                .param("days", properties.retentionDays())
                .update();
        int finishedJobs = jobs.deleteFinishedBefore(
                Instant.now().minus(Duration.ofDays(7)));
        return new RetentionResult(articles, finishedJobs);
    }
}
