package com.reviewbot.webhook;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebhookSignatureVerifierTest {

    private static final String SECRET = "test-webhook-secret-12345";
    private WebhookSignatureVerifier verifier;

    @BeforeEach
    void setUp() {
        verifier = new WebhookSignatureVerifier(SECRET);
    }

    @Test
    void shouldVerifyValidSignature() throws Exception {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);
        String signature = computeSignature(payload, SECRET);

        assertTrue(verifier.verifySignature(payload, signature));
    }

    @Test
    void shouldRejectTamperedPayload() throws Exception {
        byte[] originalPayload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);
        byte[] tamperedPayload = "{\"action\":\"closed\"}".getBytes(StandardCharsets.UTF_8);
        String signature = computeSignature(originalPayload, SECRET);

        assertFalse(verifier.verifySignature(tamperedPayload, signature));
    }

    @Test
    void shouldRejectInvalidSignatureFormat() {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        assertFalse(verifier.verifySignature(payload, "invalid_signature"));
        assertFalse(verifier.verifySignature(payload, null));
    }

    @Test
    void shouldPassWhenSecretNotConfigured() {
        WebhookSignatureVerifier emptySecretVerifier = new WebhookSignatureVerifier("");
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        assertTrue(emptySecretVerifier.verifySignature(payload, "any-sig"));
    }

    private String computeSignature(byte[] payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(payload));
    }
}

