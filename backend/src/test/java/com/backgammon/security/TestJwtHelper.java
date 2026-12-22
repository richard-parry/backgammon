package com.backgammon.security;

import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

public final class TestJwtHelper {

    public static final String DEFAULT_TEST_SECRET =
            "backgammon-local-dev-jwt-secret-change-in-production-32bytes!";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private TestJwtHelper() {
    }

    public static String validToken(String userId, String username) {
        return createToken(DEFAULT_TEST_SECRET, userId, username, "USER", Instant.now().plusSeconds(3600));
    }

    public static String validSystemToken(String userId, String username) {
        return createToken(DEFAULT_TEST_SECRET, userId, username, "SYSTEM", Instant.now().plusSeconds(3600));
    }

    public static String expiredToken(String userId, String username) {
        return createToken(DEFAULT_TEST_SECRET, userId, username, Instant.now().minusSeconds(60));
    }

    public static String wronglySignedToken(String userId, String username) {
        return createToken(
                "different-secret-key-that-does-not-match-backend-config-32bytes!",
                userId,
                username,
                Instant.now().plusSeconds(3600)
        );
    }

    public static String createToken(String secret, String userId, String username, Instant expiresAt) {
        return createToken(secret, userId, username, "USER", expiresAt);
    }

    public static String createToken(String secret, String userId, String username, String role, Instant expiresAt) {
        try {
            Map<String, Object> header = new LinkedHashMap<>();
            header.put("alg", "HS256");
            header.put("typ", "JWT");

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("iss", JwtTokenVerifier.EXPECTED_ISSUER);
            payload.put("sub", username);
            payload.put("uid", userId);
            if (role != null && !role.isBlank()) {
                payload.put("role", role);
            }
            payload.put("iat", Instant.now().getEpochSecond());
            payload.put("exp", expiresAt.getEpochSecond());

            String encodedHeader = URL_ENCODER.encodeToString(OBJECT_MAPPER.writeValueAsBytes(header));
            String encodedPayload = URL_ENCODER.encodeToString(OBJECT_MAPPER.writeValueAsBytes(payload));
            String signingInput = encodedHeader + "." + encodedPayload;

            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            String signature = URL_ENCODER.encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8)));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to mint test JWT", ex);
        }
    }
}
