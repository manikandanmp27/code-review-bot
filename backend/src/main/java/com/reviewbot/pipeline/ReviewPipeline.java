package com.reviewbot.pipeline;

import com.reviewbot.domain.Job;

public interface ReviewPipeline {

    void execute(Job job);
}

