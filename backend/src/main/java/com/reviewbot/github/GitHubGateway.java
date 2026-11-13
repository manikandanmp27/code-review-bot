package com.reviewbot.github;

import com.reviewbot.github.model.PullRequestDetails;
import com.reviewbot.github.model.ReviewResult;
import com.reviewbot.github.model.ReviewSubmission;

import java.util.Optional;

public interface GitHubGateway {

    PullRequestDetails fetchPullRequestDetails(Long installationId, String repoFullName, Integer prNumber);

    String fetchDiff(Long installationId, String repoFullName, Integer prNumber);

    Optional<String> fetchRepositoryConfig(Long installationId, String repoFullName, String ref);

    ReviewResult postReview(Long installationId, String repoFullName, Integer prNumber, ReviewSubmission submission);
}

