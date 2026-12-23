package com.backgammon.jsf.client;

import com.backgammon.jsf.dto.AuthDtos.AuthCredentialsRequest;
import com.backgammon.jsf.dto.AuthDtos.AuthResponse;
import com.backgammon.jsf.dto.AuthDtos.AuthUser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;

@Service
public class AuthApiClient {

    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public AuthApiClient(
            @Value("${backgammon.auth.url:http://127.0.0.1:8081}") String authBaseUrl,
            ObjectMapper objectMapper
    ) {
        this.objectMapper = objectMapper;
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .baseUrl(authBaseUrl.replaceAll("/+$", ""))
                .requestFactory(factory)
                .build();
    }

    public AuthResponse register(String username, String password) {
        try {
            return restClient.post()
                    .uri("/api/auth/register")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new AuthCredentialsRequest(username, password))
                    .retrieve()
                    .body(AuthResponse.class);
        } catch (RestClientResponseException ex) {
            throw translateResponseException(ex, "Registration failed");
        } catch (RestClientException ex) {
            throw new ApiClientException("Unable to reach authentication service: " + ex.getMessage(), 0, ex);
        }
    }

    public AuthResponse login(String username, String password) {
        try {
            return restClient.post()
                    .uri("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new AuthCredentialsRequest(username, password))
                    .retrieve()
                    .body(AuthResponse.class);
        } catch (RestClientResponseException ex) {
            throw translateResponseException(ex, "Sign in failed");
        } catch (RestClientException ex) {
            throw new ApiClientException("Unable to reach authentication service: " + ex.getMessage(), 0, ex);
        }
    }

    public AuthUser fetchCurrentUser(String token) {
        try {
            return restClient.get()
                    .uri("/api/auth/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .body(AuthUser.class);
        } catch (RestClientResponseException ex) {
            throw translateResponseException(ex, "Session check failed");
        } catch (RestClientException ex) {
            throw new ApiClientException("Unable to reach authentication service: " + ex.getMessage(), 0, ex);
        }
    }

    public void logout(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        try {
            restClient.post()
                    .uri("/api/auth/logout")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ignored) {
            // Stateless logout is best effort
        }
    }

    private ApiClientException translateResponseException(RestClientResponseException ex, String fallback) {
        String message = fallback + " (" + ex.getStatusCode().value() + ")";
        String body = ex.getResponseBodyAsString();
        if (body != null && !body.isBlank()) {
            try {
                JsonNode node = objectMapper.readTree(body);
                if (node.hasNonNull("error")) {
                    message = node.get("error").asText();
                } else {
                    message = body.length() > 200 ? body.substring(0, 200) : body;
                }
            } catch (Exception ignored) {
                message = body.length() > 200 ? body.substring(0, 200) : body;
            }
        }
        return new ApiClientException(message, ex.getStatusCode().value(), ex);
    }
}
