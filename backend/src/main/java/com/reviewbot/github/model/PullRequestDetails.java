package com.reviewbot.github.model;

import lombok.Builder;
import lombok.Value;

@Value
@Builder
public class PullRequestDetails {
    Integer prNumber;
    String title;
    String body;
    String headSha;
    String baseSha;
    String state;
    boolean draft;
}

