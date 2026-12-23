package com.backgammon.jsf.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;

public final class AuthDtos {

    private AuthDtos() {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AuthUser implements Serializable {
        private static final long serialVersionUID = 1L;
        private String id;
        private String username;
        private String createdAt;

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getCreatedAt() {
            return createdAt;
        }

        public void setCreatedAt(String createdAt) {
            this.createdAt = createdAt;
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AuthResponse implements Serializable {
        private static final long serialVersionUID = 1L;
        private String token;
        private String tokenType;
        private long expiresInSeconds;
        private AuthUser user;

        public String getToken() {
            return token;
        }

        public void setToken(String token) {
            this.token = token;
        }

        public String getTokenType() {
            return tokenType;
        }

        public void setTokenType(String tokenType) {
            this.tokenType = tokenType;
        }

        public long getExpiresInSeconds() {
            return expiresInSeconds;
        }

        public void setExpiresInSeconds(long expiresInSeconds) {
            this.expiresInSeconds = expiresInSeconds;
        }

        public AuthUser getUser() {
            return user;
        }

        public void setUser(AuthUser user) {
            this.user = user;
        }
    }

    public static class AuthCredentialsRequest implements Serializable {
        private static final long serialVersionUID = 1L;
        private String username;
        private String password;

        public AuthCredentialsRequest() {
        }

        public AuthCredentialsRequest(String username, String password) {
            this.username = username;
            this.password = password;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }
}
