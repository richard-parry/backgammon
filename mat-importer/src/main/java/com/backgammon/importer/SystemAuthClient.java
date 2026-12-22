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
import java.util.Map;

public class SystemAuthClient {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final String authBaseUrl;

    public SystemAuthClient(String authBaseUrl, ObjectMapper objectMapper) {
        this.authBaseUrl = authBaseUrl;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public String login(String username, String password) throws IOException, InterruptedException {
        String body = objectMapper.writeValueAsString(Map.of(
                "username", username,
                "password", password
        ));
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(authBaseUrl + "/api/auth/login"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            String err = extractErrorMessage(response.body());
            throw new IllegalStateException("System authentication failed (HTTP " + response.statusCode() + "): " + err);
        }

        JsonNode root = objectMapper.readTree(response.body());
        String token = root.path("token").asText(null);
        String role = root.path("user").path("role").asText("USER");
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("Auth service did not return a JWT token.");
        }
        if (!"SYSTEM".equalsIgnoreCase(role)) {
            throw new IllegalStateException("Authenticated account '" + username + "' does not have SYSTEM role (role=" + role + ").");
        }
        return token;
    }

    public TargetUser lookupUser(String systemToken, String username) throws IOException, InterruptedException {
        String encoded = URLEncoder.encode(username, StandardCharsets.UTF_8).replace("+", "%20");
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(authBaseUrl + "/api/auth/system/users/" + encoded))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Bearer " + systemToken)
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            String err = extractErrorMessage(response.body());
            throw new IllegalStateException("Failed to look up target user '" + username + "' (HTTP " + response.statusCode() + "): " + err);
        }

        JsonNode root = objectMapper.readTree(response.body());
        String id = root.path("id").asText(null);
        String resolvedUsername = root.path("username").asText(null);
        if (id == null || id.isBlank() || resolvedUsername == null || resolvedUsername.isBlank()) {
            throw new IllegalStateException("Auth service returned incomplete user profile for '" + username + "'.");
        }
        return new TargetUser(id, resolvedUsername);
    }

    private String extractErrorMessage(String body) {
        if (body == null || body.isBlank()) {
            return "Empty response";
        }
        try {
            JsonNode node = objectMapper.readTree(body);
            if (node.hasNonNull("error")) {
                return node.get("error").asText();
            }
        } catch (Exception ignored) {
        }
        return body.trim();
    }

    public record TargetUser(String id, String username) {
    }
}
