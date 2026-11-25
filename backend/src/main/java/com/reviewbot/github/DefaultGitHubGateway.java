package com.reviewbot.github;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.reviewbot.github.model.PullRequestDetails;
import com.reviewbot.github.model.ReviewResult;
import com.reviewbot.github.model.ReviewSubmission;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Optional;

@Component
@Slf4j
public class DefaultGitHubGateway implements GitHubGateway {

    private static final String GITHUB_API_VERSION = "2022-11-28";
    private static final String ACCEPT_GITHUB_JSON = "application/vnd.github+json";
    private static final String ACCEPT_DIFF = "application/vnd.github.v3.diff";
    private static final String ACCEPT_RAW = "application/vnd.github.raw+json";

    private final GitHubInstallationTokenService tokenService;
    private final RestClient restClient;

    @Autowired
    public DefaultGitHubGateway(GitHubInstallationTokenService tokenService, GitHubProperties properties) {
        this(tokenService, RestClient.builder().baseUrl(properties.getApiUrl()).build());
    }

    public DefaultGitHubGateway(GitHubInstallationTokenService tokenService, RestClient restClient) {
        this.tokenService = tokenService;
        this.restClient = restClient;
    }

    @Override
    public PullRequestDetails fetchPullRequestDetails(Long installationId, String repoFullName, Integer prNumber) {
        String token = tokenService.getInstallationToken(installationId);
        String[] parts = splitRepo(repoFullName);

        GitHubPrResponse response = restClient.get()
            .uri("/repos/{owner}/{repo}/pulls/{prNumber}", parts[0], parts[1], prNumber)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
            .header(HttpHeaders.ACCEPT, ACCEPT_GITHUB_JSON)
            .retrieve()
            .body(GitHubPrResponse.class);

        if (response == null) {
            throw new IllegalStateException("Failed to fetch PR details for " + repoFullName + " #" + prNumber);
        }

        return PullRequestDetails.builder()
            .prNumber(response.getNumber())
            .title(response.getTitle())
            .body(response.getBody())
            .state(response.getState())
            .draft(response.isDraft())
            .headSha(response.getHead() != null ? response.getHead().getSha() : null)
            .baseSha(response.getBase() != null ? response.getBase().getSha() : null)
            .build();
    }

    @Override
    public String fetchDiff(Long installationId, String repoFullName, Integer prNumber) {
        String token = tokenService.getInstallationToken(installationId);
        String[] parts = splitRepo(repoFullName);

        String diff = restClient.get()
            .uri("/repos/{owner}/{repo}/pulls/{prNumber}", parts[0], parts[1], prNumber)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
            .header(HttpHeaders.ACCEPT, ACCEPT_DIFF)
            .retrieve()
            .body(String.class);

        return diff != null ? diff : "";
    }

    @Override
    public Optional<String> fetchRepositoryConfig(Long installationId, String repoFullName, String ref) {
        String token = tokenService.getInstallationToken(installationId);

        Optional<String> config = fetchFileContent(token, repoFullName, ".reviewbot.yml", ref);
        if (config.isPresent()) {
            return config;
        }

        return fetchFileContent(token, repoFullName, ".github/.reviewbot.yml", ref);
    }

    private Optional<String> fetchFileContent(String token, String repoFullName, String filePath, String ref) {
        try {
            String[] parts = splitRepo(repoFullName);
            String content = restClient.get()
                .uri("/repos/{owner}/{repo}/contents/{path}?ref={ref}", parts[0], parts[1], filePath, ref)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
                .header(HttpHeaders.ACCEPT, ACCEPT_RAW)
                .retrieve()
                .body(String.class);

            return Optional.ofNullable(content);
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (Exception e) {
            log.warn("Could not fetch {} from {}: {}", filePath, repoFullName, e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public ReviewResult postReview(Long installationId, String repoFullName, Integer prNumber, ReviewSubmission submission) {
        String token = tokenService.getInstallationToken(installationId);
        String[] parts = splitRepo(repoFullName);

        GitHubReviewResponse response = restClient.post()
            .uri("/repos/{owner}/{repo}/pulls/{prNumber}/reviews", parts[0], parts[1], prNumber)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .header("X-GitHub-Api-Version", GITHUB_API_VERSION)
            .header(HttpHeaders.ACCEPT, ACCEPT_GITHUB_JSON)
            .contentType(MediaType.APPLICATION_JSON)
            .body(submission)
            .retrieve()
            .body(GitHubReviewResponse.class);

        if (response == null) {
            throw new IllegalStateException("Failed to post review for " + repoFullName + " #" + prNumber);
        }

        return ReviewResult.builder()
            .id(response.getId())
            .htmlUrl(response.getHtmlUrl())
            .state(response.getState())
            .submittedAt(response.getSubmittedAt())
            .build();
    }

    private String[] splitRepo(String repoFullName) {
        String[] parts = repoFullName.split("/", 2);
        if (parts.length == 2) {
            return parts;
        }
        return new String[]{parts[0], parts[0]};
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class GitHubPrResponse {
        private Integer number;
        private String title;
        private String body;
        private String state;
        private boolean draft;
        private GitCommitRef head;
        private GitCommitRef base;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class GitCommitRef {
        private String sha;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    static class GitHubReviewResponse {
        private Long id;

        @JsonProperty("html_url")
        private String htmlUrl;

        private String state;

        @JsonProperty("submitted_at")
        private Instant submittedAt;
    }
}

