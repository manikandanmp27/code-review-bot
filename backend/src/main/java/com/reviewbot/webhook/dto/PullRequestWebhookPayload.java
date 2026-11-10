package com.reviewbot.webhook.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class PullRequestWebhookPayload {

    private String action;
    private Integer number;

    @JsonProperty("pull_request")
    private PullRequestDto pullRequest;

    private RepositoryDto repository;
    private InstallationDto installation;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PullRequestDto {
        private Integer number;
        private HeadDto head;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class HeadDto {
        private String sha;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RepositoryDto {
        private Long id;

        @JsonProperty("full_name")
        private String fullName;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class InstallationDto {
        private Long id;
    }
}

