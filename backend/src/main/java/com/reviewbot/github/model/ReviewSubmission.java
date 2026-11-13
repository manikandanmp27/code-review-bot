package com.reviewbot.github.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Value;

import java.util.List;

@Value
@Builder
public class ReviewSubmission {
    @JsonProperty("commit_id")
    String commitSha;

    String body;

    @Builder.Default
    String event = "COMMENT";

    @Builder.Default
    List<ReviewCommentSubmission> comments = List.of();
}

