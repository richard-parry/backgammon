package com.backgammon.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AuthModels {

    private AuthModels() {
    }

    public record RegisterRequest(
            @NotBlank(message = "Username is required.")
            @Size(min = 3, max = 32, message = "Username must be between 3 and 32 characters.")
            @Pattern(
                    regexp = "^[A-Za-z0-9._-]+$",
                    message = "Username may only contain letters, numbers, dots, underscores, and hyphens."
            )
            String username,
            @NotBlank(message = "Password is required.")
            @Size(min = 6, max = 128, message = "Password must be between 6 and 128 characters.")
            String password
    ) {
    }

    public record LoginRequest(
            @NotBlank(message = "Username is required.")
            String username,
            @NotBlank(message = "Password is required.")
            String password
    ) {
    }

    public record UserProfileResponse(
            String id,
            String username,
            String role,
            Instant createdAt
    ) {
    }

    public record AuthResponse(
            String token,
            String tokenType,
            long expiresInSeconds,
            UserProfileResponse user
    ) {
    }

    public record TokenValidationResponse(
            boolean valid,
            UserProfileResponse user
    ) {
    }
}
