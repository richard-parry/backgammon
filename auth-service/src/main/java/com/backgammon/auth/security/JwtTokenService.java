package com.backgammon.auth.security;

import com.backgammon.auth.model.UserAccount;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Component
public class JwtTokenService {

    public static final String ISSUER = "backgammon-auth";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final byte[] secretBytes;
    private final long expirationMs;
    private final ObjectMapper objectMapper;

    public JwtTokenService(
            @Value("${backgammon.auth.jwt-secret}") String secret,
            @Value("${backgammon.auth.jwt-expiration-ms:86400000}") long expirationMs,
            ObjectMapper objectMapper
    ) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalArgumentException("JWT secret must be at least 32 bytes long.");
        }
        this.secretBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.expirationMs = expirationMs;
        this.objectMapper = objectMapper;
    }

    public String generateToken(UserAccount user) {
        try {
            long nowSec = Instant.now().getEpochSecond();
            long expSec = nowSec + Math.max(1L, expirationMs / 1000L);

            Map<String, Object> header = new LinkedHashMap<>();
            header.put("alg", "HS256");
            header.put("typ", "JWT");

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("iss", ISSUER);
            payload.put("sub", user.getUsername());
            payload.put("uid", user.getId());
            payload.put("role", user.getRole());
            payload.put("iat", nowSec);
            payload.put("exp", expSec);

            String encodedHeader = URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(header));
            String encodedPayload = URL_ENCODER.encodeToString(objectMapper.writeValueAsBytes(payload));
            String signingInput = encodedHeader + "." + encodedPayload;
            String signature = URL_ENCODER.encodeToString(sign(signingInput));
            return signingInput + "." + signature;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate JWT token.", ex);
        }
    }

    public Optional<JwtClaims> verifyToken(String token) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        try {
            String signingInput = parts[0] + "." + parts[1];
            byte[] providedSignature = URL_DECODER.decode(parts[2]);
            byte[] expectedSignature = sign(signingInput);
            if (!MessageDigest.isEqual(expectedSignature, providedSignature)) {
                return Optional.empty();
            }

            Map<String, Object> header = objectMapper.readValue(URL_DECODER.decode(parts[0]), MAP_TYPE);
            if (!"HS256".equals(header.get("alg"))) {
                return Optional.empty();
            }

            Map<String, Object> payload = objectMapper.readValue(URL_DECODER.decode(parts[1]), MAP_TYPE);
            if (!ISSUER.equals(payload.get("iss"))) {
                return Optional.empty();
            }

            String userId = asNonBlankString(payload.get("uid"));
            String username = asNonBlankString(payload.get("sub"));
            String role = asNonBlankString(payload.get("role"));
            if (role == null) {
                role = UserAccount.ROLE_USER;
            }
            Long expSec = asLong(payload.get("exp"));
            Long iatSec = asLong(payload.get("iat"));
            if (userId == null || username == null || expSec == null) {
                return Optional.empty();
            }

            Instant expiresAt = Instant.ofEpochSecond(expSec);
            if (!expiresAt.isAfter(Instant.now())) {
                return Optional.empty();
            }
            Instant issuedAt = iatSec != null ? Instant.ofEpochSecond(iatSec) : expiresAt;
            return Optional.of(new JwtClaims(userId, username, role, issuedAt, expiresAt));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public long getExpirationSeconds() {
        return Math.max(1L, expirationMs / 1000L);
    }

    private byte[] sign(String signingInput) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(secretBytes, HMAC_ALGORITHM));
        return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
    }

    private static String asNonBlankString(Object value) {
        if (value instanceof String str && !str.isBlank()) {
            return str;
        }
        return null;
    }

    private static Long asLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    public record JwtClaims(String userId, String username, String role, Instant issuedAt, Instant expiresAt) {
    }
}
