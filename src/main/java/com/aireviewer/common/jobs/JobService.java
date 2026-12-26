package com.aireviewer.common.jobs;

import com.aireviewer.common.enums.JobStatus;
import com.aireviewer.common.enums.JobType;
import com.aireviewer.common.enums.TargetType;
import com.aireviewer.common.error.ApiException;
import com.aireviewer.domain.Job;
import com.aireviewer.domain.repository.JobRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runs long work (doc generation, sync, reviews) on the job pool and tracks progress in the jobs table.
 * A job starts only after the caller's transaction commits; the partial unique index allows one active
 * job per (type, target).
 */
@Service
public class JobService {

    private static final Logger LOGGER = Logger.getLogger(JobService.class.getName());

    private final JobRepository jobRepository;
    private final TransactionTemplate newTx;
    private final TaskExecutor executor;

    public JobService(JobRepository jobRepository, PlatformTransactionManager txManager,
                      @Qualifier("jobExecutor") TaskExecutor executor) {
        this.jobRepository = jobRepository;
        this.executor = executor;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public Job submit(JobType type, TargetType targetType, Long targetId, Long userId, JobTask task) {
        Job job;
        try {
            job = newTx.execute(status -> {
                Job j = new Job();
                j.setType(type);
                j.setTargetType(targetType);
                j.setTargetId(targetId);
                j.setCreatedBy(userId);
                j.setMessage("Queued");
                return jobRepository.saveAndFlush(j);
            });
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("A " + type + " job is already running for this item");
        }
        Long jobId = job.getId();
        Runnable runner = () -> runJob(jobId, task);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        executor.execute(runner);
                    } else {
                        finish(jobId, JobStatus.FAILED, "Cancelled: the request was rolled back");
                    }
                }
            });
        } else {
            executor.execute(runner);
        }
        return job;
    }

    public Job get(Long jobId) {
        return jobRepository.findById(jobId).orElseThrow(() -> ApiException.notFound("Job"));
    }

    void progress(Long jobId, int percent, String message) {
        update(jobId, j -> {
            j.setProgress(Math.max(0, Math.min(99, percent)));
            j.setMessage(truncate(message));
        });
    }

    private void runJob(Long jobId, JobTask task) {
        update(jobId, j -> {
            j.setStatus(JobStatus.RUNNING);
            j.setStartedAt(Instant.now());
            j.setMessage("Running");
        });
        try {
            task.run(new JobContext(jobId, this));
            update(jobId, j -> {
                j.setStatus(JobStatus.DONE);
                j.setProgress(100);
                j.setMessage("Done");
                j.setFinishedAt(Instant.now());
            });
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Job {0} failed: {1}", new String[]{String.valueOf(jobId), String.valueOf(e.getMessage())});
            finish(jobId, JobStatus.FAILED, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    private void finish(Long jobId, JobStatus status, String error) {
        update(jobId, j -> {
            j.setStatus(status);
            j.setError(error);
            j.setMessage(status == JobStatus.FAILED ? "Failed" : "Done");
            j.setFinishedAt(Instant.now());
        });
    }

    private void update(Long jobId, Consumer<Job> change) {
        newTx.executeWithoutResult(s -> jobRepository.findById(jobId).ifPresent(j -> {
            change.accept(j);
            jobRepository.save(j);
        }));
    }

    /** Jobs that were running when the server stopped can never finish: mark them failed on startup. */
    @EventListener(ApplicationReadyEvent.class)
    public void failInterruptedJobs() {
        newTx.executeWithoutResult(s -> {
            List<Job> stale = jobRepository.findByStatusIn(List.of(JobStatus.QUEUED, JobStatus.RUNNING));
            for (Job j : stale) {
                j.setStatus(JobStatus.FAILED);
                j.setError("Server restarted while the job was running");
                j.setFinishedAt(Instant.now());
            }
        });
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 300 ? s : s.substring(0, 300);
    }
}
