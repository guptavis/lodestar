package com.lodestar.learning;

import io.github.openspacedrepetition.Scheduler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

@Configuration
public class LearningConfig {

    @Bean
    public Scheduler fsrsScheduler() {
        return Scheduler.builder()
                .learningSteps(new Duration[0])
                .relearningSteps(new Duration[0])
                .enableFuzzing(false)
                .build();
    }

    @Bean
    public Clock learningClock() {
        return Clock.systemUTC();
    }
}
