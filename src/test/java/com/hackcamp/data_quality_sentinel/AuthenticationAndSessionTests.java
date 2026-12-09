package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.User;
import com.hackcamp.data_quality_sentinel.repository.UserRepository;
import com.hackcamp.data_quality_sentinel.service.AuthService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full-stack authentication and session-security checks against the isolated
 * data_quality_sentinel_test database. Each test creates and removes its own
 * account so it does not depend on, or modify, shared demo users.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthenticationAndSessionTests {

    private static final String TEST_PASSWORD = "StrongTestPass123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String testEmail;
    private String csrfProbeEmail;
    private String additionalRegistrationEmail;

    @BeforeEach
    void createIsolatedTestUser() {
        testEmail = "auth-session-" + UUID.randomUUID() + "@example.test";
        csrfProbeEmail = null;
        additionalRegistrationEmail = null;
        assertTrue(authService.registerUser(testEmail, TEST_PASSWORD),
                "A unique authentication test account should be created");
    }

    @AfterEach
    void removeIsolatedTestUserAndLockoutState() {
        if (testEmail != null) {
            // A successful-login record clears any in-memory lockout state for
            // this unique address before the database row is removed.
            authService.recordSuccessfulLogin(testEmail);
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", testEmail);
        }
        if (csrfProbeEmail != null) {
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", csrfProbeEmail);
        }
        if (additionalRegistrationEmail != null) {
            jdbcTemplate.update("DELETE FROM users WHERE email = ?", additionalRegistrationEmail);
        }
    }


    @Test
    void registrationResponseDoesNotRevealWhetherEmailAlreadyExists() throws Exception {
        additionalRegistrationEmail = "new-registration-" + UUID.randomUUID() + "@example.test";
        Cookie csrfCookie = obtainCsrfCookie();
        String originalPasswordHash = userRepository.findByEmail(testEmail)
                .orElseThrow().getPasswordHash();

        String duplicateResponse = performRegistration(testEmail, csrfCookie);
        String newAddressResponse = performRegistration(additionalRegistrationEmail, csrfCookie);

        assertEquals(originalPasswordHash, userRepository.findByEmail(testEmail)
                        .orElseThrow().getPasswordHash(),
                "A duplicate registration request must not replace the existing password hash");
        assertEquals("/register.html?registration-requested=1", duplicateResponse);
        assertEquals(newAddressResponse, duplicateResponse,
                "Existing and newly submitted addresses must receive the same public response");
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, testEmail));
        assertEquals(1, jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, additionalRegistrationEmail));
    }

    @Test
    void staticAuthenticationPageReceivesContentSecurityPolicy() throws Exception {
        MvcResult result = mockMvc.perform(get("/login.html"))
                .andExpect(status().isOk())
                .andReturn();

        String policy = result.getResponse().getHeader("Content-Security-Policy");
        assertNotNull(policy, "Spring Security should send a Content-Security-Policy header");
        assertTrue(policy.contains("script-src 'self'"));
        assertTrue(policy.contains("style-src 'self'"));
        assertTrue(policy.contains("style-src-attr 'unsafe-inline'"));
        assertTrue(policy.contains("connect-src 'self'"));
        assertTrue(policy.contains("form-action 'self'"));
        assertTrue(policy.contains("base-uri 'self'"));
        assertTrue(policy.contains("frame-ancestors 'none'"));
        assertTrue(policy.contains("object-src 'none'"));
        assertFalse(policy.contains("script-src 'self' 'unsafe-inline'"),
                "Inline scripts must remain blocked by the CSP");
    }

    @Test
    void unauthenticatedApiRequestReturns401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void stateChangingPostWithoutValidCsrfTokenReturns403Forbidden() throws Exception {
        csrfProbeEmail = "csrf-check-" + UUID.randomUUID() + "@example.test";

        mockMvc.perform(post("/register")
                        .param("email", csrfProbeEmail)
                        .param("password", TEST_PASSWORD))
                .andExpect(status().isForbidden());

        assertFalse(userRepository.findByEmail(csrfProbeEmail).isPresent(),
                "The registration controller must not run when the CSRF token is missing");
    }

    @Test
    void successfulLoginRotatesThePreAuthenticationSessionId() throws Exception {
        MockHttpSession preAuthenticationSession = new MockHttpSession();
        String originalSessionId = preAuthenticationSession.getId();

        MvcResult loginResult = performLogin(preAuthenticationSession, obtainCsrfCookie());

        MockHttpSession authenticatedSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertNotNull(authenticatedSession, "A successful login should have an HTTP session");
        assertNotEquals(originalSessionId, authenticatedSession.getId(),
                "Spring Security should rotate the session ID after authentication");

        mockMvc.perform(get("/api/me").session(authenticatedSession))
                .andExpect(status().isOk());
    }

    @Test
    void logoutInvalidatesTheAuthenticatedSessionAndSubsequentApiRequestsReturn401() throws Exception {
        Cookie csrfCookie = obtainCsrfCookie();
        MockHttpSession preAuthenticationSession = new MockHttpSession();
        MvcResult loginResult = performLogin(preAuthenticationSession, csrfCookie);
        MockHttpSession authenticatedSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertNotNull(authenticatedSession, "The login should establish an authenticated session");
        String authenticatedSessionId = authenticatedSession.getId();

        mockMvc.perform(get("/api/me").session(authenticatedSession))
                .andExpect(status().isOk());

        // Authentication clears the previous CSRF token. Obtain a fresh one
        // before the authenticated logout request, as the frontend does.
        Cookie logoutCsrfCookie = obtainCsrfCookie();
        mockMvc.perform(post("/logout")
                        .session(authenticatedSession)
                        .cookie(logoutCsrfCookie)
                        .header("X-XSRF-TOKEN", logoutCsrfCookie.getValue()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login.html?loggedOut=1"));

        assertTrue(authenticatedSession.isInvalid(),
                "Logout should invalidate the session that was authenticated before logout");

        // A browser's subsequent request without a valid server-side session
        // must not inherit the previous authentication.
        mockMvc.perform(get("/api/me")
                        .cookie(new Cookie("JSESSIONID", authenticatedSessionId)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void registeredPasswordIsStoredAsBCryptHashAndAuthenticatesSuccessfully() throws Exception {
        User storedUser = userRepository.findByEmail(testEmail).orElseThrow();
        String storedPasswordHash = storedUser.getPasswordHash();

        assertTrue(storedPasswordHash.matches("^\\$2[aby]\\$\\d{2}\\$.*"),
                "The database password_hash should contain a BCrypt hash");
        assertNotEquals(TEST_PASSWORD, storedPasswordHash,
                "The database must never store the plaintext password");
        assertTrue(passwordEncoder.matches(TEST_PASSWORD, storedPasswordHash),
                "The configured BCrypt encoder should verify the stored hash");

        MvcResult loginResult = performLogin(new MockHttpSession(), obtainCsrfCookie());
        assertNotNull(loginResult.getRequest().getSession(false),
                "Spring Security should authenticate the user using the stored BCrypt hash");
    }

    /**
     * Uses the application's public CSRF bootstrap endpoint to obtain the
     * CookieCsrfTokenRepository cookie and submits its value in the configured
     * X-XSRF-TOKEN header, matching the real frontend's request behaviour.
     */
    private Cookie obtainCsrfCookie() throws Exception {
        MvcResult csrfResult = mockMvc.perform(get("/csrf"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie csrfCookie = csrfResult.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(csrfCookie, "The /csrf endpoint should issue the XSRF-TOKEN cookie");
        return csrfCookie;
    }


    private String performRegistration(String email, Cookie csrfCookie) throws Exception {
        MvcResult result = mockMvc.perform(post("/register")
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrfCookie.getValue())
                        .param("email", email)
                        .param("password", TEST_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        return result.getResponse().getRedirectedUrl();
    }

    private MvcResult performLogin(MockHttpSession session, Cookie csrfCookie) throws Exception {
        return mockMvc.perform(post("/login")
                        .session(session)
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrfCookie.getValue())
                        .param("email", testEmail)
                        .param("password", TEST_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/index.html"))
                .andReturn();
    }
}
