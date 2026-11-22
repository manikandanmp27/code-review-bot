package com.reviewbot.webhook;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reviewbot.domain.Job;
import com.reviewbot.domain.JobRepository;
import com.reviewbot.domain.JobStatus;
import com.reviewbot.domain.WebhookDelivery;
import com.reviewbot.domain.WebhookDeliveryRepository;
import com.reviewbot.webhook.dto.PullRequestWebhookPayload;
import com.reviewbot.webhook.dto.WebhookResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Slf4j
public class WebhookService {

    private static final Set<String> SUPPORTED_PR_ACTIONS = Set.of(
        "opened",
        "synchronize",
        "reopened"
    );

    private final WebhookSignatureVerifier signatureVerifier;
    private final WebhookDeliveryRepository webhookDeliveryRepository;
    private final JobRepository jobRepository;
    private final com.reviewbot.domain.InstallationRepository installationRepository;
    private final com.reviewbot.domain.RepositoryEntityRepository repositoryEntityRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public WebhookResponse handleWebhook(
        byte[] payloadBytes,
        String signatureHeader,
        String deliveryId,
        String eventType
    ) {
        if (!signatureVerifier.verifySignature(payloadBytes, signatureHeader)) {
            log.warn("Invalid webhook signature for delivery: {}", deliveryId);
            throw new InvalidSignatureException("Webhook signature verification failed");
        }

        if (webhookDeliveryRepository.existsById(deliveryId)) {
            log.info("Duplicate webhook delivery received: {}", deliveryId);
            return WebhookResponse.builder()
                .status("duplicate")
                .message("Delivery already processed")
                .build();
        }

        String payloadJson = new String(payloadBytes, StandardCharsets.UTF_8);

        WebhookDelivery delivery = WebhookDelivery.builder()
            .id(deliveryId)
            .eventType(eventType)
            .payload(payloadJson)
            .status("RECEIVED")
            .build();
        webhookDeliveryRepository.save(delivery);

        if ("ping".equalsIgnoreCase(eventType)) {
            delivery.setStatus("ACKNOWLEDGED");
            return WebhookResponse.builder()
                .status("acknowledged")
                .message("Ping acknowledged successfully")
                .build();
        }

        if (!"pull_request".equalsIgnoreCase(eventType)) {
            delivery.setStatus("IGNORED");
            return WebhookResponse.builder()
                .status("ignored")
                .message("Event type '" + eventType + "' is not processed")
                .build();
        }

        try {
            PullRequestWebhookPayload prPayload = objectMapper.readValue(
                payloadBytes,
                PullRequestWebhookPayload.class
            );

            String action = prPayload.getAction();
            if (action == null || !SUPPORTED_PR_ACTIONS.contains(action.toLowerCase())) {
                delivery.setStatus("IGNORED");
                return WebhookResponse.builder()
                    .status("ignored")
                    .message("Pull request action '" + action + "' does not trigger review")
                    .build();
            }

            Long installationId = prPayload.getInstallation() != null
                ? prPayload.getInstallation().getId()
                : null;
            Long repositoryId = prPayload.getRepository() != null
                ? prPayload.getRepository().getId()
                : null;
            Integer prNumber = prPayload.getNumber() != null
                ? prPayload.getNumber()
                : (prPayload.getPullRequest() != null ? prPayload.getPullRequest().getNumber() : null);
            String headSha = prPayload.getPullRequest() != null && prPayload.getPullRequest().getHead() != null
                ? prPayload.getPullRequest().getHead().getSha()
                : null;

            if (installationId == null || repositoryId == null || prNumber == null || headSha == null) {
                delivery.setStatus("FAILED");
                return WebhookResponse.builder()
                    .status("invalid")
                    .message("Missing required pull request payload fields")
                    .build();
            }

            String repoFullName = prPayload.getRepository() != null ? prPayload.getRepository().getFullName() : null;
            if (repoFullName != null) {
                com.reviewbot.domain.Installation installation = installationRepository.findByGithubInstallationId(installationId)
                    .orElseGet(() -> installationRepository.save(com.reviewbot.domain.Installation.builder()
                        .githubInstallationId(installationId)
                        .accountLogin(repoFullName.contains("/") ? repoFullName.split("/")[0] : "unknown")
                        .build()));

                repositoryEntityRepository.findByGithubRepoId(repositoryId)
                    .orElseGet(() -> repositoryEntityRepository.save(com.reviewbot.domain.RepositoryEntity.builder()
                        .githubRepoId(repositoryId)
                        .fullName(repoFullName)
                        .installation(installation)
                        .active(true)
                        .build()));
            }

            Job job = Job.builder()
                .deliveryId(deliveryId)
                .installationId(installationId)
                .repositoryId(repositoryId)
                .prNumber(prNumber)
                .headSha(headSha)
                .status(JobStatus.PENDING)
                .attempts(0)
                .build();

            job = jobRepository.save(job);
            delivery.setStatus("ENQUEUED");

            log.info("Enqueued job {} for PR #{} on repository {}", job.getId(), prNumber, repositoryId);

            return WebhookResponse.builder()
                .status("queued")
                .jobId(job.getId())
                .message("Review job enqueued successfully")
                .build();

        } catch (JsonProcessingException e) {
            log.error("Failed to parse pull_request payload for delivery {}: {}", deliveryId, e.getMessage());
            delivery.setStatus("FAILED");
            return WebhookResponse.builder()
                .status("error")
                .message("Malformed JSON payload")
                .build();
        }
    }
}

