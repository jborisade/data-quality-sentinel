package com.hackcamp.data_quality_sentinel.config; // Spring Security configuration package

import com.hackcamp.data_quality_sentinel.service.AuthService; // AuthService for login callbacks and lock state
import org.springframework.context.annotation.Bean; // Declares Spring-managed beans
import org.springframework.context.annotation.Configuration; // Marks class as a configuration source
import org.springframework.context.annotation.Lazy; // Breaks circular bean init between config and service
import org.springframework.http.HttpStatus; // HTTP status codes (e.g., 401 UNAUTHORIZED)
import org.springframework.security.authentication.LockedException; // Lockout exception check
import org.springframework.security.config.annotation.web.builders.HttpSecurity; // HTTP security DSL builder
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder; // BCrypt hashing implementation
import org.springframework.security.crypto.password.PasswordEncoder; // PasswordEncoder interface
import org.springframework.security.web.SecurityFilterChain; // Main Spring Security filter chain
import org.springframework.security.web.authentication.HttpStatusEntryPoint; // Returns status code instead of HTML redirect
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher; // Spring Security 7 request matcher

@Configuration
public class SecurityConfig {

    private final AuthService authService; // Injected lazily to avoid cycle with PasswordEncoder/UserDetailsService

    public SecurityConfig(@Lazy AuthService authService) {
        this.authService = authService; // Store AuthService reference
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(); // Use BCrypt for password hashing and verification
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // CSRF protection remains enabled by default for stateful form/session requests
                .authorizeHttpRequests(auth -> auth
                        // Public routes and static assets allowed without authentication
                        .requestMatchers("/", "/login", "/register", "/how-it-works",
                                "/css/**", "/js/**", "/images/**", "/error").permitAll()
                        // All other routes (datasets, uploads, rules, runs, etc.) require login
                        .anyRequest().authenticated()
                )
                .exceptionHandling(ex -> ex
                        // Return HTTP 401 for unauthenticated /api/** calls instead of redirecting to /login
                        .defaultAuthenticationEntryPointFor(
                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                                PathPatternRequestMatcher.withDefaults().matcher("/api/**")
                        )
                )
                .formLogin(form -> form
                        .loginPage("/login") // Custom login page endpoint
                        .usernameParameter("email") // Form field name for email
                        .passwordParameter("password") // Form field name for password
                        .successHandler((request, response, authentication) -> {
                            authService.recordSuccessfulLogin(authentication.getName()); // Reset lock & update last_login_at
                            response.sendRedirect("/datasets"); // Redirect to datasets page on success
                        })
                        .failureHandler((request, response, exception) -> {
                            String email = request.getParameter("email"); // Read submitted email
                            authService.recordFailedLogin(email); // Increment failed attempt / trigger 5-min lock
                            boolean locked = (exception instanceof LockedException) || authService.isLocked(email); // Check lock status
                            response.sendRedirect(locked ? "/login?locked" : "/login?error"); // Route to appropriate message
                        })
                        .permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/logout") // Logout POST endpoint
                        .logoutSuccessUrl("/login?logout") // Redirect after logout
                        .invalidateHttpSession(true) // Destroy server-side HTTP session
                        .deleteCookies("JSESSIONID") // Clear session cookie on client
                        .permitAll()
                );

        return http.build(); // Build and register SecurityFilterChain
    }
}