package com.hackcamp.data_quality_sentinel.service; // Service layer for registration, auth, and lockout

import com.hackcamp.data_quality_sentinel.model.User; // User domain model
import com.hackcamp.data_quality_sentinel.repository.UserRepository; // Database repository for users
import org.springframework.security.authentication.LockedException; // Signals account is locked
import org.springframework.security.core.Authentication; // Current security authentication token
import org.springframework.security.core.context.SecurityContextHolder; // Holds current thread's security context
import org.springframework.security.core.userdetails.UserDetails; // Spring Security user representation
import org.springframework.security.core.userdetails.UserDetailsService; // Hook used by Spring Security login
import org.springframework.security.core.userdetails.UsernameNotFoundException; // Thrown when email is not found
import org.springframework.security.crypto.password.PasswordEncoder; // BCrypt password encoder/matcher
import org.springframework.stereotype.Service; // Marks class as a Spring service bean

import java.time.Duration; // Time span for lock duration
import java.time.Instant; // Current timestamp for tracking lockout expiry
import java.util.Map; // Map interface for lockout tracking
import java.util.concurrent.ConcurrentHashMap; // Thread-safe map for concurrent requests

@Service
public class AuthService implements UserDetailsService {

    private static final int MAX_FAILED_ATTEMPTS = 5; // Lock account after 5 failed attempts
    private static final Duration LOCK_DURATION = Duration.ofMinutes(5); // Lockout lasts 5 minutes

    private final UserRepository userRepository; // Repository for reading/writing users
    private final PasswordEncoder passwordEncoder; // BCrypt encoder configured in SecurityConfig
    private final Map<String, LockoutState> lockouts = new ConcurrentHashMap<>(); // Tracks failed attempts per email

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository; // Inject UserRepository
        this.passwordEncoder = passwordEncoder; // Inject PasswordEncoder
    }

    public boolean registerUser(String normalizedEmail, String rawPassword) {
        // Reject duplicate emails before hashing/inserting
        if (userRepository.findByEmail(normalizedEmail).isPresent()) {
            return false;
        }
        String hashedPassword = passwordEncoder.encode(rawPassword); // Hash plain password with BCrypt
        return userRepository.save(normalizedEmail, hashedPassword); // Persist new user to MySQL
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String normalizedEmail = username == null ? "" : username.trim().toLowerCase(); // Normalize email lookup key

        // Block authentication if the account is currently inside its 5-minute lockout window
        if (isLocked(normalizedEmail)) {
            throw new LockedException("Account temporarily locked due to too many failed login attempts.");
        }

        // Look up stored user by email or throw UsernameNotFoundException
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        // Return Spring Security UserDetails using stored BCrypt hash and default USER role
        return org.springframework.security.core.userdetails.User
                .withUsername(user.getEmail())
                .password(user.getPasswordHash())
                .roles("USER")
                .build();
    }

    public void recordFailedLogin(String username) {
        String key = username == null ? "" : username.trim().toLowerCase(); // Normalize email key
        if (key.isBlank()) {
            return; // Ignore empty login submissions
        }

        Instant now = Instant.now(); // Capture current time
        lockouts.compute(key, (k, state) -> {
            // Reset previous state if first attempt or prior lockout window has already expired
            if (state == null || (state.lockedUntil != null && now.isAfter(state.lockedUntil))) {
                return new LockoutState(1, null);
            }
            int nextCount = state.failedAttempts + 1; // Increment failed attempt counter
            if (nextCount >= MAX_FAILED_ATTEMPTS) {
                return new LockoutState(nextCount, now.plus(LOCK_DURATION)); // Lock for 5 minutes at 5 failures
            }
            return new LockoutState(nextCount, null); // Keep counting without lock yet
        });
    }

    public void recordSuccessfulLogin(String username) {
        String key = username == null ? "" : username.trim().toLowerCase(); // Normalize email key
        lockouts.remove(key); // Clear any prior failed attempt counter on successful login
        userRepository.findByEmail(key)
                .ifPresent(user -> userRepository.updateLastLogin(user.getId(), Instant.now())); // Update last_login_at
    }

    public boolean isLocked(String username) {
        String key = username == null ? "" : username.trim().toLowerCase(); // Normalize email key
        LockoutState state = lockouts.get(key); // Fetch current lockout state
        if (state == null || state.lockedUntil == null) {
            return false; // Not locked
        }
        if (Instant.now().isAfter(state.lockedUntil)) {
            lockouts.remove(key); // Lockout expired, so clear state
            return false;
        }
        return true; // Still locked
    }

    public Long getCurrentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication(); // Read active session auth
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return null; // No logged-in user
        }
        String email = auth.getName(); // Logged-in user's email
        return userRepository.findByEmail(email)
                .map(user -> user.getId()) // Return database ID as Long
                .orElse(null); // Return null if not found
    }

    // Immutable record holding failed attempt count and lock expiration time
    private record LockoutState(int failedAttempts, Instant lockedUntil) {
    }
}