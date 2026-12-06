package com.hackcamp.data_quality_sentinel.security; // Security helper package for other team modules

import com.hackcamp.data_quality_sentinel.service.AuthService; // Delegates lookup to AuthService
import org.springframework.stereotype.Component; // Registers helper as a Spring bean

@Component
public class CurrentUserHelper {

    private final AuthService authService; // AuthService dependency

    public CurrentUserHelper(AuthService authService) {
        this.authService = authService; // Inject AuthService
    }

    // Returns the authenticated user's ID (Long) or null if unauthenticated
    public Long getCurrentUserId() {
        return authService.getCurrentUserId();
    }
}