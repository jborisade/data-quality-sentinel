package com.hackcamp.data_quality_sentinel.service;

import com.hackcamp.data_quality_sentinel.model.User;
import com.hackcamp.data_quality_sentinel.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AccountExpiredException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
public class AuthService implements UserDetailsService {

    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(5);
    private static final Duration ATTEMPT_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_TRACKED_EMAILS = 10_000;
    private static final int MIN_PASSWORD_CHARACTERS = 8;
    // BCrypt only processes up to 72 UTF-8 bytes. Reject longer passwords
    // rather than silently treating different long passwords as identical.
    private static final int MAX_BCRYPT_PASSWORD_BYTES = 72;
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+[.][^\\s@]+$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    // This in-memory lockout is suitable for a single local demo instance only.
    // It is bounded and cleared on restart; a deployed multi-instance service
    // should move rate limiting to a shared store or gateway.
    private final Map<String, LockoutState> lockouts = new ConcurrentHashMap<>();

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isValidEmail(String email) {
        return email != null
                && email.length() <= 254
                && EMAIL_PATTERN.matcher(email).matches();
    }

    /**
     * Masks an email before it is written to a log. Invalid and missing values
     * are replaced completely rather than risking disclosure of submitted text.
     */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "<unknown>";
        }

        String candidate = email.trim();
        if (!isValidEmail(candidate)) {
            return "<invalid-email>";
        }

        int atIndex = candidate.indexOf('@');
        String localPart = candidate.substring(0, atIndex);
        String domain = candidate.substring(atIndex + 1);
        int firstCharacter = localPart.codePointAt(0);
        // Do not let unusual control characters or malformed domain text reach logs.
        if (Character.isISOControl(firstCharacter) || !domain.matches("[A-Za-z0-9.-]+")) {
            return "<invalid-email>";
        }
        return new String(Character.toChars(firstCharacter)) + "***@" + domain;
    }

    public static boolean isValidPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_CHARACTERS) {
            return false;
        }
        return password.getBytes(StandardCharsets.UTF_8).length <= MAX_BCRYPT_PASSWORD_BYTES;
    }

    public boolean registerUser(String email, String rawPassword) {
        String normalizedEmail = normalizeEmail(email);
        if (!isValidEmail(normalizedEmail)) {
            throw new IllegalArgumentException("Please enter a valid email address.");
        }
        if (!isValidPassword(rawPassword)) {
            throw new IllegalArgumentException(
                    "Password must be at least 8 characters and no more than 72 UTF-8 bytes.");
        }

        // Every valid registration attempt performs the same BCrypt operation
        // and attempts the same INSERT. UserRepository handles the unique-email
        // constraint and returns false for an existing address, avoiding a
        // separate existence lookup that would make timing comparisons easier.
        String hashedPassword = passwordEncoder.encode(rawPassword);
        return userRepository.save(normalizedEmail, hashedPassword);
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        String normalizedEmail = normalizeEmail(username);

        if (isLocked(normalizedEmail)) {
            throw new LockedException("Account temporarily locked due to too many failed login attempts.");
        }

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        return org.springframework.security.core.userdetails.User
                .withUsername(user.getEmail())
                .password(user.getPasswordHash())
                .roles("USER")
                .build();
    }

    public void recordFailedLogin(String username) {
        recordFailedLogin(username, "unknown", "authentication_failed");
    }

    /**
     * Records one failed authentication without ever logging the submitted
     * email, password, password hash, or exception message.
     *
     * @return the current failed-attempt count, or zero when it was not tracked
     */
    public int recordFailedLogin(String username, String clientIp, String failureReason) {
        String key = normalizeEmail(username);
        String safeIp = safeClientIp(clientIp);
        String safeReason = safeFailureReason(failureReason);
        if (key.isBlank()) {
            logger.warn(
                    "event=login_failed email={} clientIp={} reason={} failedAttempts=0 attemptTracking=skipped",
                    maskEmail(username), safeIp, safeReason);
            return 0;
        }

        Instant now = Instant.now();
        if (!lockouts.containsKey(key) && lockouts.size() >= MAX_TRACKED_EMAILS) {
            purgeOldAttempts(now);
            // Do not allow arbitrary email submissions to grow this map forever.
            if (lockouts.size() >= MAX_TRACKED_EMAILS) {
                logger.warn(
                        "event=login_failed email={} clientIp={} reason={} failedAttempts=0 attemptTracking=capacity_reached",
                        maskEmail(key), safeIp, safeReason);
                return 0;
            }
        }

        int[] failedAttempts = {0};
        boolean[] lockActivated = {false};
        boolean[] lockAlreadyActive = {false};
        Instant[] lockedUntil = {null};

        lockouts.compute(key, (email, state) -> {
            if (state == null
                    || now.isAfter(state.lastAttemptAt().plus(ATTEMPT_WINDOW))
                    || (state.lockedUntil() != null && !now.isBefore(state.lockedUntil()))) {
                failedAttempts[0] = 1;
                return new LockoutState(1, null, now);
            }
            // Do not extend an active lockout when the same email is retried.
            if (state.lockedUntil() != null && now.isBefore(state.lockedUntil())) {
                failedAttempts[0] = state.failedAttempts();
                lockAlreadyActive[0] = true;
                lockedUntil[0] = state.lockedUntil();
                return state;
            }

            int nextCount = state.failedAttempts() + 1;
            Instant newLockedUntil = nextCount >= MAX_FAILED_ATTEMPTS ? now.plus(LOCK_DURATION) : null;
            failedAttempts[0] = nextCount;
            if (newLockedUntil != null) {
                lockActivated[0] = true;
                lockedUntil[0] = newLockedUntil;
            }
            return new LockoutState(nextCount, newLockedUntil, now);
        });

        String maskedEmail = maskEmail(key);
        logger.warn(
                "event=login_failed email={} clientIp={} reason={} failedAttempts={}",
                maskedEmail, safeIp, safeReason, failedAttempts[0]);

        if (lockActivated[0]) {
            logger.warn(
                    "event=account_lockout email={} clientIp={} status=locked reason=threshold_reached failedAttempts={} lockDurationSeconds={}",
                    maskedEmail, safeIp, failedAttempts[0], LOCK_DURATION.toSeconds());
        } else if (lockAlreadyActive[0]) {
            long remainingSeconds = Math.max(0L, Duration.between(now, lockedUntil[0]).toSeconds());
            logger.warn(
                    "event=account_lockout email={} clientIp={} status=active failedAttempts={} remainingSeconds={}",
                    maskedEmail, safeIp, failedAttempts[0], remainingSeconds);
        }

        return failedAttempts[0];
    }

    /**
     * Logs an attempt rejected by Spring Security because an existing lockout
     * was active. This method deliberately does not increment or extend it.
     */
    public int logActiveLockoutAttempt(String username, String clientIp) {
        String key = normalizeEmail(username);
        LockoutState state = key.isBlank() ? null : lockouts.get(key);
        int failedAttempts = state == null ? 0 : state.failedAttempts();
        long remainingSeconds = state == null || state.lockedUntil() == null
                ? 0L
                : Math.max(0L, Duration.between(Instant.now(), state.lockedUntil()).toSeconds());

        String maskedEmail = maskEmail(username);
        String safeIp = safeClientIp(clientIp);
        logger.warn(
                "event=login_failed email={} clientIp={} reason=account_locked failedAttempts={}",
                maskedEmail, safeIp, failedAttempts);
        logger.warn(
                "event=account_lockout email={} clientIp={} status=active failedAttempts={} remainingSeconds={}",
                maskedEmail, safeIp, failedAttempts, remainingSeconds);
        return failedAttempts;
    }

    private static String safeClientIp(String clientIp) {
        if (clientIp == null || clientIp.isBlank()) {
            return "unknown";
        }

        String candidate = clientIp.trim();
        if ("unknown".equalsIgnoreCase(candidate)) {
            return "unknown";
        }
        // Accept only IP-address characters, preventing control characters or
        // arbitrary header text from creating forged/multiline log entries.
        return candidate.length() <= 64 && candidate.matches("[0-9A-Fa-f:.%]+")
                ? candidate
                : "unknown";
    }

    private static String safeFailureReason(String reason) {
        if (reason == null) {
            return "authentication_failed";
        }
        return switch (reason) {
            case "bad_credentials", "account_locked", "account_disabled", "account_expired",
                    "credentials_expired", "authentication_failed" -> reason;
            default -> "authentication_failed";
        };
    }

    /** Returns a fixed reason label; exception messages are intentionally ignored. */
    public static String failureReason(AuthenticationException exception) {
        if (exception instanceof LockedException) {
            return "account_locked";
        }
        if (exception instanceof DisabledException) {
            return "account_disabled";
        }
        if (exception instanceof AccountExpiredException) {
            return "account_expired";
        }
        if (exception instanceof CredentialsExpiredException) {
            return "credentials_expired";
        }
        if (exception instanceof BadCredentialsException) {
            return "bad_credentials";
        }
        return "authentication_failed";
    }

    private void purgeOldAttempts(Instant now) {
        Instant cutoff = now.minus(ATTEMPT_WINDOW);
        lockouts.entrySet().removeIf(entry -> {
            LockoutState state = entry.getValue();
            boolean old = state.lastAttemptAt().isBefore(cutoff);
            boolean notCurrentlyLocked = state.lockedUntil() == null || !now.isBefore(state.lockedUntil());
            return old && notCurrentlyLocked;
        });
    }

    public void recordSuccessfulLogin(String username) {
        String key = normalizeEmail(username);
        lockouts.remove(key);
        userRepository.findByEmail(key)
                .ifPresent(user -> userRepository.updateLastLogin(user.getId(), Instant.now()));
    }

    public boolean isLocked(String username) {
        String key = normalizeEmail(username);
        LockoutState state = lockouts.get(key);
        if (state == null || state.lockedUntil() == null) {
            return false;
        }
        Instant now = Instant.now();
        if (!now.isBefore(state.lockedUntil())) {
            lockouts.remove(key, state);
            return false;
        }
        return true;
    }

    /**
     * Gets the database ID for the authenticated session. Never take a user ID
     * from a URL, form field or request body when checking data ownership.
     */
    public Long getCurrentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }

        String email = normalizeEmail(authentication.getName());
        return userRepository.findByEmail(email)
                .map(User::getId)
                .orElse(null);
    }

    private record LockoutState(int failedAttempts, Instant lockedUntil, Instant lastAttemptAt) {
    }
}
