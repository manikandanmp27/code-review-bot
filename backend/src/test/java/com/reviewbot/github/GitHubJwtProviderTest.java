package com.reviewbot.github;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GitHubJwtProviderTest {

    private KeyPair testKeyPair;
    private GitHubProperties properties;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        testKeyPair = generator.generateKeyPair();

        properties = new GitHubProperties();
        properties.setAppId("123456");

        String pkcs8Pem = "-----BEGIN PRIVATE KEY-----\n" +
            Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(testKeyPair.getPrivate().getEncoded()) +
            "\n-----END PRIVATE KEY-----";
        properties.setPrivateKey(pkcs8Pem);
    }

    @Test
    void shouldGenerateValidSignedJwt() throws Exception {
        GitHubJwtProvider provider = new GitHubJwtProvider(properties);

        String jwt = provider.generateAppToken();
        assertNotNull(jwt);

        String[] parts = jwt.split("\\.");
        assertEquals(3, parts.length);

        String header = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8);
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);

        assertTrue(header.contains("\"alg\":\"RS256\""));
        assertTrue(payload.contains("\"iss\":\"123456\""));

        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(testKeyPair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.UTF_8));
        assertTrue(verifier.verify(Base64.getUrlDecoder().decode(parts[2])));
    }

    @Test
    void shouldParsePkcs8PemCorrectly() {
        String pkcs8Pem = "-----BEGIN PRIVATE KEY-----\n" +
            Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(testKeyPair.getPrivate().getEncoded()) +
            "\n-----END PRIVATE KEY-----";

        assertNotNull(GitHubJwtProvider.parsePemPrivateKey(pkcs8Pem));
    }
}

