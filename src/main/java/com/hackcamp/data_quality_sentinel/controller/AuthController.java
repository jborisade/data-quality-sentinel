package com.hackcamp.data_quality_sentinel.controller;

import com.hackcamp.data_quality_sentinel.service.AuthService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Map;

@Controller
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/login")
    public String showLoginPage() {
        return "redirect:/login.html";
    }

    @GetMapping("/register")
    public String showRegisterPage() {
        return "redirect:/register.html";
    }

    @PostMapping("/register")
    public String handleRegister(@RequestParam("email") String email,
                                 @RequestParam("password") String password) {
        String normalizedEmail = AuthService.normalizeEmail(email);

        if (!AuthService.isValidEmail(normalizedEmail)) {
            return "redirect:/register.html?error=invalid-email";
        }
        if (!AuthService.isValidPassword(password)) {
            return "redirect:/register.html?error=weak-password";
        }

        // Do not expose whether an address was already registered. A new
        // address is created; a duplicate is left unchanged, but both receive
        // the same public response.
        authService.registerUser(normalizedEmail, password);
        return "redirect:/register.html?registration-requested=1";
    }

    // This route is protected by SecurityConfig. No client-supplied user ID is used.
    @GetMapping("/api/me")
    @ResponseBody
    public ResponseEntity<Map<String, String>> currentUser(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("email", authentication.getName()));
    }

    // Resolve the deferred token now so CookieCsrfTokenRepository writes the
    // XSRF-TOKEN cookie. The browser copies it into the X-XSRF-TOKEN header.
    @GetMapping("/csrf")
    @ResponseBody
    public ResponseEntity<Map<String, String>> csrfToken(CsrfToken token) {
        token.getToken();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", "ready"));
    }
}
