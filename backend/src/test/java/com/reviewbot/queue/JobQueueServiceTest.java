package com.reviewbot.queue;

import com.reviewbot.domain.Job;
import com.reviewbot.domain.JobRepository;
import com.reviewbot.domain.JobStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobQueueServiceTest {

    @Mock
    private JobRepository jobRepository;

    private JobQueueService jobQueueService;

    @BeforeEach
    void setUp() {
        jobQueueService = new JobQueueService(jobRepository);
    }

    @Test
    void shouldClaimPendingJobAndIncrementAttempts() {
        Job pendingJob = Job.builder()
            .id(1L)
            .status(JobStatus.PENDING)
            .attempts(0)
            .build();

        when(jobRepository.claimNextPendingJob()).thenReturn(Optional.of(pendingJob));
        when(jobRepository.save(any(Job.class))).thenAnswer(i -> i.getArgument(0));

        Optional<Job> claimed = jobQueueService.claimNextJob();

        assertTrue(claimed.isPresent());
        assertEquals(JobStatus.PROCESSING, claimed.get().getStatus());
        assertEquals(1, claimed.get().getAttempts());
    }

    @Test
    void shouldReturnEmptyWhenNoPendingJobs() {
        when(jobRepository.claimNextPendingJob()).thenReturn(Optional.empty());

        Optional<Job> claimed = jobQueueService.claimNextJob();

        assertTrue(claimed.isEmpty());
    }

    @Test
    void shouldMarkJobCompleted() {
        Job job = Job.builder()
            .id(10L)
            .status(JobStatus.PROCESSING)
            .lastError("previous error")
            .build();

        when(jobRepository.findById(10L)).thenReturn(Optional.of(job));

        jobQueueService.markCompleted(10L);

        assertEquals(JobStatus.COMPLETED, job.getStatus());
        assertNull(job.getLastError());
        verify(jobRepository).save(job);
    }

    @Test
    void shouldScheduleRetryWithExponentialBackoffWhenUnderMaxAttempts() {
        Job job = Job.builder()
            .id(5L)
            .status(JobStatus.PROCESSING)
            .attempts(1)
            .build();

        when(jobRepository.findById(5L)).thenReturn(Optional.of(job));
        Instant before = Instant.now();

        jobQueueService.handleFailure(5L, new RuntimeException("timeout"), 3);

        assertEquals(JobStatus.PENDING, job.getStatus());
        assertTrue(job.getRunAfter().isAfter(before.plusSeconds(8)));
        assertTrue(job.getLastError().contains("RuntimeException: timeout"));
        verify(jobRepository).save(job);
    }

    @Test
    void shouldMarkJobFailedWhenMaxAttemptsReached() {
        Job job = Job.builder()
            .id(6L)
            .status(JobStatus.PROCESSING)
            .attempts(3)
            .build();

        when(jobRepository.findById(6L)).thenReturn(Optional.of(job));

        jobQueueService.handleFailure(6L, new IllegalStateException("permanent"), 3);

        assertEquals(JobStatus.FAILED, job.getStatus());
        assertTrue(job.getLastError().contains("IllegalStateException: permanent"));
        verify(jobRepository).save(job);
    }

    @Test
    void shouldCalculateExponentialBackoffCorrectly() {
        assertEquals(10L, jobQueueService.computeBackoffSeconds(1));
        assertEquals(30L, jobQueueService.computeBackoffSeconds(2));
        assertEquals(90L, jobQueueService.computeBackoffSeconds(3));
    }

    @Test
    void shouldReclaimAndFailStaleJobs() {
        when(jobRepository.reclaimStaleJobs(any(Instant.class), eq(3), any(Instant.class))).thenReturn(1);
        when(jobRepository.failTimedOutJobs(any(Instant.class), eq(3), any(Instant.class))).thenReturn(0);

        jobQueueService.reclaimStaleJobs(300L, 3);

        verify(jobRepository).reclaimStaleJobs(any(Instant.class), eq(3), any(Instant.class));
        verify(jobRepository).failTimedOutJobs(any(Instant.class), eq(3), any(Instant.class));
    }
}

