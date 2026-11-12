package com.reviewbot.queue;

import com.reviewbot.domain.Job;
import com.reviewbot.domain.JobRepository;
import com.reviewbot.domain.JobStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class JobQueueService {

    private static final int MAX_ERROR_LENGTH = 2000;
    private static final long BASE_BACKOFF_SECONDS = 10L;

    private final JobRepository jobRepository;

    @Transactional
    public Optional<Job> claimNextJob() {
        Optional<Job> maybeJob = jobRepository.claimNextPendingJob();
        if (maybeJob.isEmpty()) {
            return Optional.empty();
        }

        Job job = maybeJob.get();
        job.setStatus(JobStatus.PROCESSING);
        job.setAttempts(job.getAttempts() + 1);
        return Optional.of(jobRepository.save(job));
    }

    @Transactional
    public void markCompleted(Long jobId) {
        jobRepository.findById(jobId).ifPresent(job -> {
            job.setStatus(JobStatus.COMPLETED);
            job.setLastError(null);
            jobRepository.save(job);
            log.info("Job {} marked COMPLETED", jobId);
        });
    }

    @Transactional
    public void handleFailure(Long jobId, Throwable error, int maxAttempts) {
        jobRepository.findById(jobId).ifPresent(job -> {
            String errorMessage = formatErrorMessage(error);
            job.setLastError(errorMessage);

            if (job.getAttempts() < maxAttempts) {
                long delaySeconds = computeBackoffSeconds(job.getAttempts());
                job.setStatus(JobStatus.PENDING);
                job.setRunAfter(Instant.now().plusSeconds(delaySeconds));
                log.warn(
                    "Job {} failed (attempt {}/{}). Retrying in {}s",
                    jobId,
                    job.getAttempts(),
                    maxAttempts,
                    delaySeconds
                );
            } else {
                job.setStatus(JobStatus.FAILED);
                log.error(
                    "Job {} permanently FAILED after {} attempts: {}",
                    jobId,
                    job.getAttempts(),
                    errorMessage
                );
            }
            jobRepository.save(job);
        });
    }

    @Transactional
    public void reclaimStaleJobs(long lockTimeoutSeconds, int maxAttempts) {
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(lockTimeoutSeconds);

        int reclaimed = jobRepository.reclaimStaleJobs(cutoff, maxAttempts, now);
        int failed = jobRepository.failTimedOutJobs(cutoff, maxAttempts, now);

        if (reclaimed > 0 || failed > 0) {
            log.warn("Stale job recovery: reclaimed={}, failed={}", reclaimed, failed);
        }
    }

    long computeBackoffSeconds(int attempts) {
        int exponent = Math.max(0, attempts - 1);
        return BASE_BACKOFF_SECONDS * (long) Math.pow(3, exponent);
    }

    private String formatErrorMessage(Throwable error) {
        if (error == null) {
            return "Unknown error";
        }
        String message = error.getClass().getSimpleName() + ": " +
            (error.getMessage() != null ? error.getMessage() : "no message");
        if (message.length() > MAX_ERROR_LENGTH) {
            return message.substring(0, MAX_ERROR_LENGTH);
        }
        return message;
    }
}

