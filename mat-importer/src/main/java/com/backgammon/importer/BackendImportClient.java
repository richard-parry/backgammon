package com.backgammon.importer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

public class BackendImportClient {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String backendBaseUrl;

    public BackendImportClient(String backendBaseUrl, ObjectMapper objectMapper) {
        this.backendBaseUrl = backendBaseUrl;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public ExistsCheckResult checkExists(String token, String contentHash) throws IOException, InterruptedException {
        String encodedHash = URLEncoder.encode(contentHash, StandardCharsets.UTF_8);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(backendBaseUrl + "/api/imports/mat/exists?contentHash=" + encodedHash))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Duplicate check failed (HTTP " + response.statusCode() + "): " + extractError(response.body()));
        }

        JsonNode root = objectMapper.readTree(response.body());
        return new ExistsCheckResult(
                root.path("alreadyImported").asBoolean(false),
                root.path("existingMatchId").asText(null),
                root.path("reason").asText(null)
        );
    }

    public ImportOutcome importFile(
            String token,
            String filename,
            String content,
            String playerName,
            SystemAuthClient.TargetUser targetUser
    ) throws IOException, InterruptedException {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("filename", filename);
        payload.put("content", content);
        if (playerName != null && !playerName.isBlank()) {
            payload.put("playerName", playerName);
        }
        if (targetUser != null) {
            payload.put("targetUserId", targetUser.id());
            payload.put("targetUsername", targetUser.username());
        }

        String json = objectMapper.writeValueAsString(payload);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(backendBaseUrl + "/api/imports/mat"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() == 201 || response.statusCode() == 200) {
            JsonNode root = objectMapper.readTree(response.body());
            return new ImportOutcome(
                    ImportStatus.IMPORTED,
                    root.path("matchId").asText(null),
                    root.path("gamesImported").asInt(0),
                    root.path("message").asText("Imported")
            );
        }
        if (response.statusCode() == 409) {
            JsonNode root = tryParseJson(response.body());
            String existingId = root != null ? root.path("existingMatchId").asText(null) : null;
            String message = root != null ? root.path("error").asText("Already imported") : "Already imported";
            return new ImportOutcome(ImportStatus.SKIPPED_DUPLICATE, existingId, 0, message);
        }
        return new ImportOutcome(
                ImportStatus.FAILED,
                null,
                0,
                "HTTP " + response.statusCode() + ": " + extractError(response.body())
        );
    }

    private JsonNode tryParseJson(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String extractError(String body) {
        JsonNode node = tryParseJson(body);
        if (node != null && node.hasNonNull("error")) {
            return node.get("error").asText();
        }
        return body == null ? "Empty response" : body.trim();
    }

    public enum ImportStatus {
        IMPORTED,
        SKIPPED_DUPLICATE,
        DRY_RUN_WOULD_IMPORT,
        FAILED
    }

    public record ExistsCheckResult(boolean alreadyImported, String existingMatchId, String reason) {
    }

    public record ImportOutcome(ImportStatus status, String matchId, int gamesImported, String message) {
    }
}
