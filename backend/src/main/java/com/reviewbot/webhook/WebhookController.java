package com.reviewbot.webhook;

import com.reviewbot.webhook.dto.WebhookResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/webhooks")
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookService webhookService;

    @PostMapping(value = "/github", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<WebhookResponse> receiveGitHubWebhook(
        @RequestBody byte[] payload,
        @RequestHeader(value = "X-Hub-Signature-256", required = false) String signatureHeader,
        @RequestHeader("X-GitHub-Delivery") String deliveryId,
        @RequestHeader("X-GitHub-Event") String eventType
    ) {
        WebhookResponse response = webhookService.handleWebhook(payload, signatureHeader, deliveryId, eventType);
        return ResponseEntity.ok(response);
    }
}

