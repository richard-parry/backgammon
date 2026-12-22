package com.backgammon.mat;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/**
 * Normalizes line endings and computes SHA-256 hashes for Jellyfish {@code .mat} content.
 */
public final class MatContentHasher {

    private MatContentHasher() {
    }

    public static String normalizeLineEndings(String content) {
        if (content == null) {
            return "";
        }
        String normalized = content;
        if (!normalized.isEmpty() && normalized.charAt(0) == '\uFEFF') {
            normalized = normalized.substring(1);
        }
        return normalized.replace("\r\n", "\n").replace('\r', '\n');
    }

    public static String sha256(String content) {
        String normalized = normalizeLineEndings(content);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available.", ex);
        }
    }
}
