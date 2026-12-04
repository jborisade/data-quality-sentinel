package com.hackcamp.data_quality_sentinel.repository; // Data access package for user queries

import com.hackcamp.data_quality_sentinel.model.User; // User entity model
import org.springframework.dao.DuplicateKeyException; // Thrown on unique email constraint violation
import org.springframework.jdbc.core.JdbcTemplate; // Spring JDBC helper for parameterized queries
import org.springframework.jdbc.core.RowMapper; // Maps SQL result rows to User objects
import org.springframework.stereotype.Repository; // Registers bean in Spring persistence layer

import java.sql.ResultSet; // JDBC row cursor
import java.sql.SQLException; // SQL error checked exception
import java.sql.Timestamp; // Converts SQL DATETIME/TIMESTAMP values
import java.time.Instant; // Java time instant
import java.util.List; // Query result list
import java.util.Optional; // Safe wrapper when a user may not exist

@Repository
public class UserRepository {

    private final JdbcTemplate jdbcTemplate; // Injected JdbcTemplate bean

    public UserRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate; // Store JdbcTemplate reference
    }

    // Converts each row of the users table into a User object
    private static final RowMapper<User> USER_ROW_MAPPER = new RowMapper<>() {
        @Override
        public User mapRow(ResultSet rs, int rowNum) throws SQLException {
            Timestamp createdTs = rs.getTimestamp("created_at"); // Read created_at column
            Timestamp lastLoginTs = rs.getTimestamp("last_login_at"); // Read nullable last_login_at column

            return new User(
                    rs.getLong("id"), // Read id column
                    rs.getString("email"), // Read email column
                    rs.getString("password_hash"), // Read password_hash column
                    createdTs != null ? createdTs.toInstant() : null, // Convert created_at if present
                    lastLoginTs != null ? lastLoginTs.toInstant() : null // Convert last_login_at if present
            );
        }
    };

    public Optional<User> findByEmail(String email) {
        // Use ? placeholder so user input is safely bound as a parameter (prevents SQL injection)
        String sql = "SELECT id, email, password_hash, created_at, last_login_at FROM users WHERE email = ?";
        List<User> results = jdbcTemplate.query(sql, USER_ROW_MAPPER, email); // Execute query with bound email
        return results.stream().findFirst(); // Return first matching user or empty Optional
    }

    public Optional<User> findById(Long id) {
        // Parameterized lookup by primary key ID
        String sql = "SELECT id, email, password_hash, created_at, last_login_at FROM users WHERE id = ?";
        List<User> results = jdbcTemplate.query(sql, USER_ROW_MAPPER, id); // Execute query with bound ID
        return results.stream().findFirst(); // Return matching user or empty Optional
    }

    public boolean save(String email, String passwordHash) {
        // Insert new user row; created_at defaults in database and last_login_at starts NULL
        String sql = "INSERT INTO users (email, password_hash) VALUES (?, ?)";
        try {
            int rows = jdbcTemplate.update(sql, email, passwordHash); // Run insert statement
            return rows == 1; // True when exactly one row was inserted
        } catch (DuplicateKeyException ex) {
            return false; // Return false if email already exists (UNIQUE constraint)
        }
    }

    public void updateLastLogin(Long userId, Instant loggedInAt) {
        // Update last_login_at after a successful login
        String sql = "UPDATE users SET last_login_at = ? WHERE id = ?";
        jdbcTemplate.update(sql, Timestamp.from(loggedInAt), userId); // Bind timestamp and user ID
    }
}