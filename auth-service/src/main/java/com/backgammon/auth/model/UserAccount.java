package com.backgammon.auth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "user_accounts")
public class UserAccount {

    public static final String ROLE_USER = "USER";
    public static final String ROLE_SYSTEM = "SYSTEM";

    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @Column(length = 32, nullable = false)
    private String username;

    @Column(name = "username_normalized", length = 32, nullable = false, unique = true)
    private String usernameNormalized;

    @Column(name = "password_hash", length = 100, nullable = false)
    private String passwordHash;

    @Column(name = "role", length = 32)
    private String role;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    protected UserAccount() {
    }

    public UserAccount(
            String id,
            String username,
            String usernameNormalized,
            String passwordHash,
            Instant createdAt
    ) {
        this(id, username, usernameNormalized, passwordHash, ROLE_USER, createdAt);
    }

    public UserAccount(
            String id,
            String username,
            String usernameNormalized,
            String passwordHash,
            String role,
            Instant createdAt
    ) {
        this.id = id;
        this.username = username;
        this.usernameNormalized = usernameNormalized;
        this.passwordHash = passwordHash;
        this.role = (role == null || role.isBlank()) ? ROLE_USER : role;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getUsernameNormalized() {
        return usernameNormalized;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getRole() {
        return (role == null || role.isBlank()) ? ROLE_USER : role;
    }

    public void setRole(String role) {
        this.role = (role == null || role.isBlank()) ? ROLE_USER : role;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }
}
