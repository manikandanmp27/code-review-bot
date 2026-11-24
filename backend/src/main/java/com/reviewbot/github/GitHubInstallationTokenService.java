package com.reviewbot.github;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@Slf4j
public class GitHubInstallationTokenService {

    private static final long REFRESH_BUFFER_SECONDS = 300L;

    private final GitHubJwtProvider jwtProvider;
    private final RestClient restClient;
    private final Map<Long, CachedToken> tokenCache = new ConcurrentHashMap<>();

    @Autowired
    public GitHubInstallationTokenService(GitHubJwtProvider jwtProvider, GitHubProperties properties) {
        this(jwtProvider, RestClient.builder().baseUrl(properties.getApiUrl()).build());
    }

    public GitHubInstallationTokenService(GitHubJwtProvider jwtProvider, RestClient restClient) {
        this.jwtProvider = jwtProvider;
        this.restClient = restClient;
    }

    public String getInstallationToken(Long installationId) {
        CachedToken cached = tokenCache.get(installationId);
        Instant now = Instant.now();

        if (cached != null && cached.expiresAt().isAfter(now.plusSeconds(REFRESH_BUFFER_SECONDS))) {
            return cached.token();
        }

        return refreshToken(installationId);
    }

    public synchronized String refreshToken(Long installationId) {
        CachedToken cached = tokenCache.get(installationId);
        Instant now = Instant.now();
        if (cached != null && cached.expiresAt().isAfter(now.plusSeconds(REFRESH_BUFFER_SECONDS))) {
            return cached.token();
        }

        String appJwt = jwtProvider.generateAppToken();
        log.info("Requesting new installation access token for installationId={}", installationId);

        InstallationTokenResponse response = restClient.post()
            .uri("/app/installations/{installation_id}/access_tokens", installationId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + appJwt)
            .header(HttpHeaders.ACCEPT, "application/vnd.github+json")
            .contentType(MediaType.APPLICATION_JSON)
            .retrieve()
            .body(InstallationTokenResponse.class);

        if (response == null || response.getToken() == null) {
            throw new IllegalStateException("Empty response received when requesting installation token for " + installationId);
        }

        Instant expiresAt = response.getExpiresAt() != null
            ? response.getExpiresAt()
            : now.plusSeconds(3600);

        tokenCache.put(installationId, new CachedToken(response.getToken(), expiresAt));
        log.info("Cached installation token for installationId={}, expiresAt={}", installationId, expiresAt);

        return response.getToken();
    }

    public record CachedToken(String token, Instant expiresAt) {
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class InstallationTokenResponse {
        private String token;

        @JsonProperty("expires_at")
        private Instant expiresAt;
    }
}

