package com.lodestar.schedule;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(RetentionScheduler.class);

    private final RetentionService retention;

    public RetentionScheduler(RetentionService retention) {
        this.retention = retention;
    }

    @Scheduled(cron = "${app.retention-cron:0 30 3 * * *}")
    public void purgeNightly() {
        RetentionService.RetentionResult result = retention.purge();
        log.info("Retention removed {} articles and {} jobs",
                result.articlesDeleted(), result.jobsDeleted());
    }
}
