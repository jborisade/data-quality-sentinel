package com.hackcamp.data_quality_sentinel.security;

import com.hackcamp.data_quality_sentinel.service.AuthService;
import org.springframework.stereotype.Component;

/**
 * Shared helper for controllers that need the current owner's database ID.
 * Always derive this value from the authenticated server-side session; never
 * accept userId from a URL, query string, form field or JSON request body.
 */
@Component
public class CurrentUserHelper {

    private final AuthService authService;

    public CurrentUserHelper(AuthService authService) {
        this.authService = authService;
    }

    /** Returns the authenticated user's database ID, or null if unavailable. */
    public Long getCurrentUserId() {
        return authService.getCurrentUserId();
    }
}
