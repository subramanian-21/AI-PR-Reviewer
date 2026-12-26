package com.aireviewer.common.jobs;

public record JobContext(Long jobId, JobService jobService) {

    public void progress(int percent, String message) {
        jobService.progress(jobId, percent, message);
    }
}
