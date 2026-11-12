package com.reviewbot.queue;

import com.reviewbot.domain.Job;
import com.reviewbot.pipeline.ReviewPipeline;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JobWorkerTest {

    @Mock
    private JobQueueService jobQueueService;

    @Mock
    private ReviewPipeline reviewPipeline;

    private JobWorker jobWorker;

    @BeforeEach
    void setUp() {
        jobWorker = new JobWorker(jobQueueService, reviewPipeline);
    }

    @Test
    void shouldPollAndExecuteAvailableJobs() {
        Job job1 = Job.builder().id(1L).build();
        Job job2 = Job.builder().id(2L).build();

        when(jobQueueService.claimNextJob())
            .thenReturn(Optional.of(job1))
            .thenReturn(Optional.of(job2))
            .thenReturn(Optional.empty());

        jobWorker.pollAndProcessJobs();

        verify(reviewPipeline).execute(job1);
        verify(reviewPipeline).execute(job2);
        verify(jobQueueService).markCompleted(1L);
        verify(jobQueueService).markCompleted(2L);
        verify(jobQueueService, never()).handleFailure(any(), any(), anyInt());
    }

    @Test
    void shouldHandleExecutionFailureWithoutCrashingPoller() {
        Job job1 = Job.builder().id(1L).build();
        Job job2 = Job.builder().id(2L).build();
        RuntimeException failure = new RuntimeException("pipeline error");

        when(jobQueueService.claimNextJob())
            .thenReturn(Optional.of(job1))
            .thenReturn(Optional.of(job2))
            .thenReturn(Optional.empty());
        doThrow(failure).when(reviewPipeline).execute(job1);

        jobWorker.pollAndProcessJobs();

        verify(jobQueueService).handleFailure(eq(1L), eq(failure), eq(3));
        verify(jobQueueService, never()).markCompleted(1L);
        verify(reviewPipeline, times(1)).execute(job2);
        verify(jobQueueService).markCompleted(2L);
    }
}

