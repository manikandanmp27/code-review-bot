package com.reviewbot.pipeline;

import com.reviewbot.domain.Job;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class StubReviewPipeline implements ReviewPipeline {

    @Override
    public void execute(Job job) {
        log.info(
            "Stub pipeline executing job {}: repo={}, pr=#{}, headSha={}, attempt={}",
            job.getId(),
            job.getRepositoryId(),
            job.getPrNumber(),
            job.getHeadSha(),
            job.getAttempts()
        );
    }
}

