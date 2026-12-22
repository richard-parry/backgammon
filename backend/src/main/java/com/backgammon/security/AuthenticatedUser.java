package com.backgammon.security;

public record AuthenticatedUser(String userId, String username, String role) {

    public AuthenticatedUser(String userId, String username) {
        this(userId, username, "USER");
    }

    public boolean isSystem() {
        return "SYSTEM".equalsIgnoreCase(role);
    }
}
