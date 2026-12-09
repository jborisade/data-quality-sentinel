package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.model.QualityRule;
import com.hackcamp.data_quality_sentinel.model.RuleCreateRequest;
import com.hackcamp.data_quality_sentinel.model.ValidationRunPreparation;
import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.UserRepository;
import com.hackcamp.data_quality_sentinel.service.AuthService;
import com.hackcamp.data_quality_sentinel.service.CsvData;
import com.hackcamp.data_quality_sentinel.service.DatasetService;
import com.hackcamp.data_quality_sentinel.service.QualityRuleService;
import com.hackcamp.data_quality_sentinel.service.ValidationRunService;
import jakarta.servlet.http.Cookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Reusable integration-test support for ownership checks.
 *
 * The helper creates real users, datasets, rules and completed runs in the
 * isolated test database, and authenticates through the application's actual
 * form-login and CookieCsrfTokenRepository configuration.
 */
final class OwnershipTestSupport {

    static final String TEST_PASSWORD = "OwnershipTestPass123!";

    private final MockMvc mockMvc;
    private final AuthService authService;
    private final UserRepository userRepository;
    private final DatasetService datasetService;
    private final QualityRuleService qualityRuleService;
    private final ValidationRunService validationRunService;
    private final RawDatasetRepository rawDatasetRepository;
    private final JdbcTemplate jdbcTemplate;

    OwnershipTestSupport(
            MockMvc mockMvc,
            AuthService authService,
            UserRepository userRepository,
            DatasetService datasetService,
            QualityRuleService qualityRuleService,
            ValidationRunService validationRunService,
            RawDatasetRepository rawDatasetRepository,
            JdbcTemplate jdbcTemplate) {
        this.mockMvc = mockMvc;
        this.authService = authService;
        this.userRepository = userRepository;
        this.datasetService = datasetService;
        this.qualityRuleService = qualityRuleService;
        this.validationRunService = validationRunService;
        this.rawDatasetRepository = rawDatasetRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    long registerUser(String email) {
        assertTrue(authService.registerUser(email, TEST_PASSWORD),
                "The unique test user should be registered");
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    long createDataset(long ownerId, String filename, String header, List<List<String>> rows) {
        String fileHash = UUID.randomUUID().toString().replace("-", "").repeat(2);
        return datasetService.importDataset(
                ownerId,
                filename,
                fileHash,
                new CsvData(List.of(header), rows));
    }

    QualityRule createRule(
            long ownerId,
            long datasetId,
            String type,
            String column,
            Map<String, Object> params) {
        return qualityRuleService.createRuleForUser(
                        datasetId,
                        ownerId,
                        new RuleCreateRequest(type, column, params))
                .orElseThrow(() -> new AssertionError("The owned test dataset should accept its rule"));
    }

    long createCompletedRun(long ownerId, long datasetId) {
        ValidationRunPreparation preparation = validationRunService
                .prepareRunForUser(datasetId, ownerId)
                .orElseThrow(() -> new AssertionError("The owned test dataset should be eligible for a run"));
        long runId = preparation.run().runId();
        validationRunService.executePreparedRunForUser(preparation, ownerId);
        return runId;
    }

    MockHttpSession loginAs(String email) throws Exception {
        Cookie csrfCookie = obtainCsrfCookie(null);
        MockHttpSession preAuthenticationSession = new MockHttpSession();

        MvcResult result = mockMvc.perform(post("/login")
                        .session(preAuthenticationSession)
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrfCookie.getValue())
                        .param("email", email)
                        .param("password", TEST_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/index.html"))
                .andReturn();

        MockHttpSession authenticatedSession = (MockHttpSession) result.getRequest().getSession(false);
        assertNotNull(authenticatedSession, "Successful login should create an authenticated session");
        mockMvc.perform(get("/api/me").session(authenticatedSession))
                .andExpect(status().isOk());
        return authenticatedSession;
    }

    Cookie obtainCsrfCookie(MockHttpSession session) throws Exception {
        var request = get("/csrf");
        if (session != null) {
            request.session(session);
        }
        MvcResult result = mockMvc.perform(request)
                .andExpect(status().isOk())
                .andReturn();
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        assertNotNull(cookie, "The CSRF bootstrap endpoint should issue XSRF-TOKEN");
        return cookie;
    }

    /** Drop any dynamic raw tables before deleting the account and its FK-owned rows. */
    void cleanupUser(String email) {
        if (email == null) {
            return;
        }

        authService.recordSuccessfulLogin(email);
        userRepository.findByEmail(email).ifPresent(user -> {
            List<Long> datasetIds = jdbcTemplate.queryForList(
                    "SELECT id FROM datasets WHERE user_id = ?", Long.class, user.getId());
            for (Long datasetId : datasetIds) {
                // The table name is composed only from a database-generated numeric ID.
                rawDatasetRepository.dropRawTable(datasetId);
            }
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId());
        });
    }
}
