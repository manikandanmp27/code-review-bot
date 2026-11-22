package com.reviewbot.webhook;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reviewbot.domain.Job;
import com.reviewbot.domain.JobRepository;
import com.reviewbot.domain.JobStatus;
import com.reviewbot.domain.WebhookDelivery;
import com.reviewbot.domain.WebhookDeliveryRepository;
import com.reviewbot.webhook.dto.WebhookResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebhookServiceTest {

    @Mock
    private WebhookSignatureVerifier signatureVerifier;

    @Mock
    private WebhookDeliveryRepository webhookDeliveryRepository;

    @Mock
    private JobRepository jobRepository;

    @Mock
    private com.reviewbot.domain.InstallationRepository installationRepository;

    @Mock
    private com.reviewbot.domain.RepositoryEntityRepository repositoryEntityRepository;

    private WebhookService webhookService;

    @BeforeEach
    void setUp() {
        webhookService = new WebhookService(
            signatureVerifier,
            webhookDeliveryRepository,
            jobRepository,
            installationRepository,
            repositoryEntityRepository,
            new ObjectMapper()
        );
    }

    @Test
    void shouldThrowExceptionWhenSignatureInvalid() {
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);
        when(signatureVerifier.verifySignature(payload, "invalid")).thenReturn(false);

        assertThrows(InvalidSignatureException.class, () ->
            webhookService.handleWebhook(payload, "invalid", "del-1", "pull_request")
        );
    }

    @Test
    void shouldReturnDuplicateWhenDeliveryAlreadyExists() {
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);
        when(signatureVerifier.verifySignature(payload, "valid")).thenReturn(true);
        when(webhookDeliveryRepository.existsById("del-1")).thenReturn(true);

        WebhookResponse response = webhookService.handleWebhook(payload, "valid", "del-1", "pull_request");

        assertEquals("duplicate", response.getStatus());
        verify(jobRepository, never()).save(any());
    }

    @Test
    void shouldAcknowledgePingEvent() {
        byte[] payload = "{}".getBytes(StandardCharsets.UTF_8);
        when(signatureVerifier.verifySignature(payload, "valid")).thenReturn(true);
        when(webhookDeliveryRepository.existsById("del-ping")).thenReturn(false);

        WebhookResponse response = webhookService.handleWebhook(payload, "valid", "del-ping", "ping");

        assertEquals("acknowledged", response.getStatus());
        verify(webhookDeliveryRepository).save(any(WebhookDelivery.class));
        verify(jobRepository, never()).save(any());
    }

    @Test
    void shouldEnqueueJobForPullRequestOpened() {
        String json = """
            {
              "action": "opened",
              "number": 10,
              "pull_request": {
                "number": 10,
                "head": { "sha": "abc1234" }
              },
              "repository": { "id": 999, "full_name": "owner/repo" },
              "installation": { "id": 888 }
            }
            """;
        byte[] payload = json.getBytes(StandardCharsets.UTF_8);

        when(signatureVerifier.verifySignature(payload, "valid")).thenReturn(true);
        when(webhookDeliveryRepository.existsById("del-pr-1")).thenReturn(false);
        when(jobRepository.save(any(Job.class))).thenAnswer(invocation -> {
            Job j = invocation.getArgument(0);
            j.setId(100L);
            return j;
        });

        WebhookResponse response = webhookService.handleWebhook(payload, "valid", "del-pr-1", "pull_request");

        assertEquals("queued", response.getStatus());
        assertEquals(100L, response.getJobId());

        ArgumentCaptor<Job> jobCaptor = ArgumentCaptor.forClass(Job.class);
        verify(jobRepository).save(jobCaptor.capture());

        Job savedJob = jobCaptor.getValue();
        assertEquals(888L, savedJob.getInstallationId());
        assertEquals(999L, savedJob.getRepositoryId());
        assertEquals(10, savedJob.getPrNumber());
        assertEquals("abc1234", savedJob.getHeadSha());
        assertEquals(JobStatus.PENDING, savedJob.getStatus());
    }

    @Test
    void shouldIgnoreUnsupportedPullRequestAction() {
        String json = """
            {
              "action": "closed",
              "number": 10,
              "pull_request": { "number": 10, "head": { "sha": "abc1234" } },
              "repository": { "id": 999 },
              "installation": { "id": 888 }
            }
            """;
        byte[] payload = json.getBytes(StandardCharsets.UTF_8);

        when(signatureVerifier.verifySignature(payload, "valid")).thenReturn(true);
        when(webhookDeliveryRepository.existsById("del-pr-closed")).thenReturn(false);

        WebhookResponse response = webhookService.handleWebhook(payload, "valid", "del-pr-closed", "pull_request");

        assertEquals("ignored", response.getStatus());
        verify(jobRepository, never()).save(any());
    }
}

