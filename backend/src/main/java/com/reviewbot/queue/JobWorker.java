package com.reviewbot.queue;

import com.reviewbot.domain.Job;
import com.reviewbot.pipeline.ReviewPipeline;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "app.queue.enabled", havingValue = "true", matchIfMissing = true)
public class JobWorker {

    private static final int MAX_JOBS_PER_POLL = 10;

    private final JobQueueService jobQueueService;
    private final ReviewPipeline reviewPipeline;

    @Value("${app.queue.max-attempts:3}")
    private int maxAttempts = 3;

    @Value("${app.queue.lock-timeout-seconds:300}")
    private long lockTimeoutSeconds = 300L;

    @Scheduled(fixedDelayString = "${app.queue.poll-interval-ms:2000}")
    public void pollAndProcessJobs() {
        for (int i = 0; i < MAX_JOBS_PER_POLL; i++) {
            Optional<Job> claimed = jobQueueService.claimNextJob();
            if (claimed.isEmpty()) {
                break;
            }
            executeJob(claimed.get());
        }
    }

    @Scheduled(fixedDelayString = "${app.queue.reclaim-interval-ms:60000}")
    public void reclaimStaleJobs() {
        jobQueueService.reclaimStaleJobs(lockTimeoutSeconds, maxAttempts);
    }

    void executeJob(Job job) {
        try {
            reviewPipeline.execute(job);
            jobQueueService.markCompleted(job.getId());
        } catch (Exception e) {
            log.error("Job {} failed during execution: {}", job.getId(), e.getMessage(), e);
            jobQueueService.handleFailure(job.getId(), e, maxAttempts);
        }
    }
}

