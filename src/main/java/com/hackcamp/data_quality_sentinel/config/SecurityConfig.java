package com.hackcamp.data_quality_sentinel.config;

import com.hackcamp.data_quality_sentinel.model.AuditAction;
import com.hackcamp.data_quality_sentinel.service.AuditService;
import com.hackcamp.data_quality_sentinel.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

@Configuration
public class SecurityConfig {

    private static final Logger logger = LoggerFactory.getLogger(SecurityConfig.class);
    private static final String CONTENT_SECURITY_POLICY = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self'",
            // Only the chart's validated numeric style attributes need this exception.
            "style-src-attr 'unsafe-inline'",
            "img-src 'self' data:",
            "font-src 'self' data:",
            "connect-src 'self'",
            "form-action 'self'",
            "base-uri 'self'",
            "frame-ancestors 'none'",
            "object-src 'none'");

    private final AuthService authService;
    private final AuditService auditService;

    // Keep this false for local http://localhost development. Set
    // APP_COOKIE_SECURE=true when the application is served over HTTPS.
    @Value("${app.security.cookie-secure:false}")
    private boolean secureCookies;

    // Only trust X-Forwarded-For when a trusted reverse proxy removes any
    // client-supplied value and writes its own forwarding header.
    @Value("${app.security.trust-forwarded-headers:false}")
    private boolean trustForwardedHeaders;

    public SecurityConfig(@Lazy AuthService authService, @Lazy AuditService auditService) {
        this.authService = authService;
        this.auditService = auditService;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // BCrypt generates a unique random salt for every password hash.
        // Strength 12 is deliberately used for newly registered accounts.
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        CookieCsrfTokenRepository csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookiePath("/");
        csrfRepository.setCookieCustomizer(cookie -> cookie
                .sameSite("Lax")
                .secure(secureCookies));

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfRepository)
                        // The SPA reads the CSRF cookie and copies its raw value
                        // into X-XSRF-TOKEN. The JSESSIONID cookie remains HttpOnly.
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
                .headers(headers -> headers
                        .contentSecurityPolicy(policy -> policy.policyDirectives(CONTENT_SECURITY_POLICY)))
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        // Rotate the session ID after authentication to prevent
                        // session-fixation attacks.
                        .sessionFixation(fixation -> fixation.changeSessionId()))
                .authorizeHttpRequests(auth -> auth
                        // Login and registration pages plus their static assets.
                        // The root and index.html are intentionally NOT public.
                        .requestMatchers(
                                "/login", "/register", "/login.html", "/register.html",
                                "/css/**", "/js/**", "/images/**", "/error", "/csrf", "/favicon.ico"
                        ).permitAll()
                        // All application pages and APIs require an authenticated session.
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        // API clients receive a real 401 instead of an HTML login redirect.
                        .defaultAuthenticationEntryPointFor(
                                (request, response, authenticationException) -> {
                                    // Anonymous upload requests are rejected by the security
                                    // filter before UploadController can run, so record that
                                    // rejection here with no client-supplied identity.
                                    if ("POST".equalsIgnoreCase(request.getMethod())
                                            && isDatasetUploadRequest(request)) {
                                        logger.warn(
                                                "event=upload_rejected userId=unknown reason=unauthenticated_user fileSizeBytes=-1");
                                    }
                                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                                },
                                PathPatternRequestMatcher.withDefaults().matcher("/api/**")))
                .formLogin(form -> form
                        .loginPage("/login.html")
                        // This is the URL the browser's POST must reach. It is
                        // deliberately different from the static login page URL.
                        .loginProcessingUrl("/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .successHandler((request, response, authentication) -> {
                            authService.recordSuccessfulLogin(authentication.getName());
                            logger.info("event=login_success email={} clientIp={}",
                                    AuthService.maskEmail(authentication.getName()),
                                    extractClientIp(request));
                            auditService.recordForEmail(authentication.getName(), AuditAction.LOGIN_SUCCESS, null);
                            response.sendRedirect("/index.html");
                        })
                        .failureHandler((request, response, exception) -> {
                            String email = request.getParameter("email");
                            String clientIp = extractClientIp(request);

                            // A repeated request during an existing lock must not
                            // extend the lockout indefinitely.
                            if (exception instanceof LockedException) {
                                authService.logActiveLockoutAttempt(email, clientIp);
                            } else {
                                authService.recordFailedLogin(
                                        email,
                                        clientIp,
                                        AuthService.failureReason(exception));
                            }

                            boolean locked = exception instanceof LockedException
                                    || authService.isLocked(email);
                            // Many LOGIN_FAILED lines for one email = someone guessing passwords.
                            auditService.recordForEmail(email,
                                    locked ? AuditAction.ACCOUNT_LOCKED : AuditAction.LOGIN_FAILED, null);
                            response.sendRedirect(locked
                                    ? "/login.html?locked"
                                    : "/login.html?error");
                        })
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .addLogoutHandler((request, response, authentication) -> {
                            if (authentication != null) {
                                auditService.recordForEmail(authentication.getName(), AuditAction.LOGOUT, null);
                            }
                        })
                        .logoutSuccessUrl("/login.html?loggedOut=1")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll());

        return http.build();
    }

    private boolean isDatasetUploadRequest(HttpServletRequest request) {
        if (request == null || request.getRequestURI() == null) {
            return false;
        }
        String contextPath = request.getContextPath() == null ? "" : request.getContextPath();
        String requestPath = request.getRequestURI().substring(contextPath.length());
        return "/api/datasets".equals(requestPath);
    }

    /**
     * Gets the first forwarded address only when forwarding headers are
     * explicitly trusted; otherwise uses the servlet connection's remote IP.
     */
    private String extractClientIp(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }

        if (trustForwardedHeaders) {
            String forwardedFor = request.getHeader("X-Forwarded-For");
            if (forwardedFor != null && !forwardedFor.isBlank()) {
                String firstAddress = forwardedFor.split(",", 2)[0].trim();
                String safeForwardedAddress = safeIpValue(firstAddress);
                if (!"unknown".equals(safeForwardedAddress)) {
                    return safeForwardedAddress;
                }
            }
        }

        return safeIpValue(request.getRemoteAddr());
    }

    private static String safeIpValue(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }

        String candidate = value.trim();
        if ("unknown".equalsIgnoreCase(candidate)) {
            return "unknown";
        }
        // Reject whitespace, commas, control characters and arbitrary header text.
        return candidate.length() <= 64 && candidate.matches("[0-9A-Fa-f:.%]+")
                ? candidate
                : "unknown";
    }
}
