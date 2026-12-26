package com.aireviewer.common.jobs;

@FunctionalInterface
public interface JobTask {
    void run(JobContext context) throws Exception;
}
