package com.reviewbot.github.model;

import lombok.Builder;
import lombok.Value;

import java.time.Instant;

@Value
@Builder
public class ReviewResult {
    Long id;
    String htmlUrl;
    String state;
    Instant submittedAt;
}

