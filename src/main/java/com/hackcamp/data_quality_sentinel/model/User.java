package com.hackcamp.data_quality_sentinel.model;

import java.time.Instant; // Used for UTC timestamp fields from MySQL

public class User {

    private Long id; // Primary key matching users.id (BIGINT)
    private String email; // Unique login email matching users.email
    private String passwordHash; // BCrypt password hash matching users.password_hash
    private Instant createdAt; // Account creation timestamp from users.created_at
    private Instant lastLoginAt; // Last successful login timestamp from users.last_login_at

    public User() {
        // Default constructor required by frameworks and row mappers
    }

    public User(Long id, String email, String passwordHash, Instant createdAt, Instant lastLoginAt) {
        this.id = id; // Assign user ID
        this.email = email; // Assign user email
        this.passwordHash = passwordHash; // Assign hashed password
        this.createdAt = createdAt; // Assign creation time
        this.lastLoginAt = lastLoginAt; // Assign last login time
    }

    public Long getId() {
        return id; // Return user ID
    }

    public void setId(Long id) {
        this.id = id; // Update user ID
    }

    public String getEmail() {
        return email; // Return email address
    }

    public void setEmail(String email) {
        this.email = email; // Update email address
    }

    public String getPasswordHash() {
        return passwordHash; // Return BCrypt password hash
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash; // Update BCrypt password hash
    }

    public Instant getCreatedAt() {
        return createdAt; // Return creation timestamp
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt; // Update creation timestamp
    }

    public Instant getLastLoginAt() {
        return lastLoginAt; // Return last login timestamp
    }

    public void setLastLoginAt(Instant lastLoginAt) {
        this.lastLoginAt = lastLoginAt; // Update last login timestamp
    }
}

