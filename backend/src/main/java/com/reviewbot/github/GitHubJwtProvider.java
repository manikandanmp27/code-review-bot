package com.reviewbot.github;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Instant;
import java.util.Base64;

@Component
@Slf4j
public class GitHubJwtProvider {

    private final GitHubProperties properties;
    private PrivateKey cachedPrivateKey;

    public GitHubJwtProvider(GitHubProperties properties) {
        this.properties = properties;
    }

    public String generateAppToken() {
        PrivateKey privateKey = loadPrivateKey();
        String appId = properties.getAppId();
        if (appId == null || appId.isBlank()) {
            throw new IllegalStateException("app.github.app-id is not configured");
        }

        Instant now = Instant.now();
        long iat = now.minusSeconds(60).getEpochSecond();
        long exp = now.plusSeconds(9 * 60).getEpochSecond();

        String headerJson = "{\"alg\":\"RS256\",\"typ\":\"JWT\"}";
        String payloadJson = String.format("{\"iat\":%d,\"exp\":%d,\"iss\":\"%s\"}", iat, exp, appId);

        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String encodedHeader = encoder.encodeToString(headerJson.getBytes(StandardCharsets.UTF_8));
        String encodedPayload = encoder.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String dataToSign = encodedHeader + "." + encodedPayload;

        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(dataToSign.getBytes(StandardCharsets.UTF_8));
            byte[] signedBytes = signature.sign();
            String encodedSignature = encoder.encodeToString(signedBytes);

            return dataToSign + "." + encodedSignature;
        } catch (Exception e) {
            throw new RuntimeException("Failed to sign GitHub App JWT", e);
        }
    }

    synchronized PrivateKey loadPrivateKey() {
        if (cachedPrivateKey != null) {
            return cachedPrivateKey;
        }

        String rawPem = properties.getPrivateKey();
        if (rawPem == null || rawPem.isBlank()) {
            String keyPath = properties.getPrivateKeyPath();
            if (keyPath == null || keyPath.isBlank()) {
                throw new IllegalStateException("Neither app.github.private-key nor app.github.private-key-path is configured");
            }
            try {
                rawPem = Files.readString(Path.of(keyPath));
            } catch (IOException e) {
                throw new RuntimeException("Failed to read private key from path: " + keyPath, e);
            }
        }

        cachedPrivateKey = parsePemPrivateKey(rawPem);
        return cachedPrivateKey;
    }

    public static PrivateKey parsePemPrivateKey(String pemContent) {
        try {
            boolean isPkcs1 = pemContent.contains("BEGIN RSA PRIVATE KEY");
            String cleaned = pemContent
                .replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s+", "");

            byte[] derBytes = Base64.getDecoder().decode(cleaned);
            if (isPkcs1) {
                derBytes = wrapPkcs1ToPkcs8(derBytes);
            }

            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            return keyFactory.generatePrivate(new PKCS8EncodedKeySpec(derBytes));
        } catch (Exception e) {
            throw new IllegalArgumentException("Failed to parse RSA private key from PEM", e);
        }
    }

    private static byte[] wrapPkcs1ToPkcs8(byte[] pkcs1Bytes) {
        byte[] rsaAlgorithmId = new byte[]{
            0x30, 0x0d, 0x06, 0x09, 0x2a, (byte) 0x86, 0x48, (byte) 0x86,
            (byte) 0xf7, 0x0d, 0x01, 0x01, 0x01, 0x05, 0x00
        };
        byte[] octetString = encodeAsn1(0x04, pkcs1Bytes);
        byte[] version = new byte[]{0x02, 0x01, 0x00};

        byte[] content = new byte[version.length + rsaAlgorithmId.length + octetString.length];
        System.arraycopy(version, 0, content, 0, version.length);
        System.arraycopy(rsaAlgorithmId, 0, content, version.length, rsaAlgorithmId.length);
        System.arraycopy(octetString, 0, content, version.length + rsaAlgorithmId.length, octetString.length);

        return encodeAsn1(0x30, content);
    }

    private static byte[] encodeAsn1(int tag, byte[] data) {
        int length = data.length;
        if (length < 128) {
            byte[] result = new byte[2 + length];
            result[0] = (byte) tag;
            result[1] = (byte) length;
            System.arraycopy(data, 0, result, 2, length);
            return result;
        } else if (length < 256) {
            byte[] result = new byte[3 + length];
            result[0] = (byte) tag;
            result[1] = (byte) 0x81;
            result[2] = (byte) length;
            System.arraycopy(data, 0, result, 3, length);
            return result;
        } else {
            byte[] result = new byte[4 + length];
            result[0] = (byte) tag;
            result[1] = (byte) 0x82;
            result[2] = (byte) ((length >> 8) & 0xff);
            result[3] = (byte) (length & 0xff);
            System.arraycopy(data, 0, result, 4, length);
            return result;
        }
    }
}

