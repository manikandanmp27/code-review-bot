package com.reviewbot.webhook;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.reviewbot.webhook.dto.WebhookResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(WebhookController.class)
class WebhookControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private WebhookService webhookService;

    @Test
    void shouldReturnOkWhenWebhookIsProcessed() throws Exception {
        WebhookResponse expectedResponse = WebhookResponse.builder()
            .status("queued")
            .jobId(42L)
            .message("Review job enqueued successfully")
            .build();

        when(webhookService.handleWebhook(any(byte[].class), eq("sha256=test"), eq("del-1"), eq("pull_request")))
            .thenReturn(expectedResponse);

        String payload = "{\"action\":\"opened\"}";

        mockMvc.perform(post("/webhooks/github")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Hub-Signature-256", "sha256=test")
                .header("X-GitHub-Delivery", "del-1")
                .header("X-GitHub-Event", "pull_request")
                .content(payload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("queued"))
            .andExpect(jsonPath("$.jobId").value(42));
    }

    @Test
    void shouldReturnUnauthorizedWhenSignatureFails() throws Exception {
        when(webhookService.handleWebhook(any(byte[].class), eq("sha256=invalid"), eq("del-1"), eq("pull_request")))
            .thenThrow(new InvalidSignatureException("Webhook signature verification failed"));

        mockMvc.perform(post("/webhooks/github")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-Hub-Signature-256", "sha256=invalid")
                .header("X-GitHub-Delivery", "del-1")
                .header("X-GitHub-Event", "pull_request")
                .content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldReturnBadRequestWhenMissingHeaders() throws Exception {
        mockMvc.perform(post("/webhooks/github")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest());
    }
}

