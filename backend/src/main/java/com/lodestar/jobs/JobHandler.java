package com.lodestar.jobs;

public interface JobHandler {

    String type();

    void handle(Job job);
}
