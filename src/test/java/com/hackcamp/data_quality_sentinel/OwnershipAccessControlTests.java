package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.repository.RawDatasetRepository;
import com.hackcamp.data_quality_sentinel.repository.UserRepository;
import com.hackcamp.data_quality_sentinel.service.AuthService;
import com.hackcamp.data_quality_sentinel.service.DatasetService;
import com.hackcamp.data_quality_sentinel.service.QualityRuleService;
import com.hackcamp.data_quality_sentinel.service.ValidationRunService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end ownership tests proving that userB cannot discover or manipulate
 * userA's datasets, rules, validation runs, reports or rejected rows.
 *
 * All test data is created in the isolated data_quality_sentinel_test database
 * and removed after each test. Requests authenticate through real form login.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class OwnershipAccessControlTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DatasetService datasetService;

    @Autowired
    private QualityRuleService qualityRuleService;

    @Autowired
    private ValidationRunService validationRunService;

    @Autowired
    private RawDatasetRepository rawDatasetRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private OwnershipTestSupport support;
    private String userAEmail;
    private String userBEmail;
    private long userAId;
    private long userBId;
    private long userADatasetId;
    private long userARuleId;
    private long userARunId;
    private long userBDatasetId;
    private long userBReferenceDatasetId;
    private MockHttpSession userBSession;

    @BeforeEach
    void createTwoUsersAndSeedUserAResources() throws Exception {
        support = new OwnershipTestSupport(
                mockMvc,
                authService,
                userRepository,
                datasetService,
                qualityRuleService,
                validationRunService,
                rawDatasetRepository,
                jdbcTemplate);

        String suffix = UUID.randomUUID().toString().replace("-", "");
        userAEmail = "ownership-a-" + suffix + "@example.test";
        userBEmail = "ownership-b-" + suffix + "@example.test";

        userAId = support.registerUser(userAEmail);
        userBId = support.registerUser(userBEmail);

        // One blank source value ensures the completed A run has a rejected row
        // for the rejected-row ownership endpoint to protect.
        userADatasetId = support.createDataset(
                userAId,
                "user-a-source.csv",
                "email",
                List.of(List.of("valid-a@example.test"), List.of("")));
        var userARule = support.createRule(
                userAId, userADatasetId, "NOT_NULL", "email", Map.of());
        userARuleId = userARule.id();
        userARunId = support.createCompletedRun(userAId, userADatasetId);

        // userB owns a source dataset and a separate reference dataset. These
        // let the foreign-key execution case begin with a valid B-owned rule,
        // then simulate a corrupted/tampered stored reference to userA.
        userBDatasetId = support.createDataset(
                userBId,
                "user-b-source.csv",
                "email",
                List.of(List.of("valid-b@example.test")));
        userBReferenceDatasetId = support.createDataset(
                userBId,
                "user-b-reference.csv",
                "email",
                List.of(List.of("valid-b@example.test")));

        userBSession = support.loginAs(userBEmail);
    }

    @AfterEach
    void removeUsersAndTheirTestData() {
        if (userBSession != null && !userBSession.isInvalid()) {
            userBSession.invalidate();
        }
        if (support != null) {
            // Deleting each user cascades relational rows; helper also drops
            // the per-dataset ds_<id>_raw tables, which are outside FK cascade.
            support.cleanupUser(userAEmail);
            support.cleanupUser(userBEmail);
        }
    }

    @Test
    void profile_userBCannotReadUserADatasetProfile() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/datasets/{datasetId}/profile", userADatasetId)
                        .session(userBSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);
    }

    @Test
    void rules_userBCannotListUserARules() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/datasets/{datasetId}/rules", userADatasetId)
                        .session(userBSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);
    }

    @Test
    void rules_userBCannotCreateRuleOnUserADataset() throws Exception {
        String body = "{\"type\":\"NOT_NULL\",\"column\":\"email\",\"params\":{}}";
        Cookie csrf = support.obtainCsrfCookie(userBSession);

        MvcResult result = mockMvc.perform(post("/api/datasets/{datasetId}/rules", userADatasetId)
                        .session(userBSession)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);
    }

    @Test
    void ruleDeletion_userBCannotDeleteUserARule() throws Exception {
        Cookie csrf = support.obtainCsrfCookie(userBSession);

        MvcResult result = mockMvc.perform(delete("/api/rules/{ruleId}", userARuleId)
                        .session(userBSession)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);

        Integer active = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rules WHERE id = ? AND is_active = TRUE",
                Integer.class,
                userARuleId);
        assertEquals(1, active, "A rejected cross-owner delete must not archive userA's rule");
    }

    @Test
    void runStart_userBCannotStartValidationForUserADataset() throws Exception {
        Cookie csrf = support.obtainCsrfCookie(userBSession);
        int before = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM runs WHERE dataset_id = ?",
                Integer.class,
                userADatasetId);

        MvcResult result = mockMvc.perform(post("/api/datasets/{datasetId}/runs", userADatasetId)
                        .session(userBSession)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);

        int after = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM runs WHERE dataset_id = ?",
                Integer.class,
                userADatasetId);
        assertEquals(before, after, "A rejected cross-owner run request must not create a run");
    }

    @Test
    void runReport_userBCannotReadUserARunReport() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/runs/{runId}", userARunId)
                        .session(userBSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);
    }

    @Test
    void rejectedRows_userBCannotReadUserARunRejectedRows() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/runs/{runId}/rejected", userARunId)
                        .session(userBSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);
    }

    @Test
    void runHistory_userBCannotReadUserADatasetRunHistory() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/datasets/{datasetId}/runs", userADatasetId)
                        .session(userBSession))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);
    }

    @Test
    void foreignKey_userBCannotCreateRuleReferencingUserADataset() throws Exception {
        String body = "{\"type\":\"FOREIGN_KEY\",\"column\":\"email\","
                + "\"params\":{\"refDatasetId\":" + userADatasetId
                + ",\"refColumn\":\"email\"}}";
        Cookie csrf = support.obtainCsrfCookie(userBSession);

        MvcResult result = mockMvc.perform(post("/api/datasets/{datasetId}/rules", userBDatasetId)
                        .session(userBSession)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andReturn();
        assertNoUserADataWasReturned(result);

        Integer leakedRuleCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM rules WHERE dataset_id = ? AND rule_type = 'FOREIGN_KEY'",
                Integer.class,
                userBDatasetId);
        assertEquals(0, leakedRuleCount,
                "A cross-owner reference must be rejected before the new rule is stored");
    }

    @Test
    void foreignKey_userBCannotExecuteStoredRuleReferencingUserADataset() throws Exception {
        // First create a valid B-owned FK rule to a B-owned reference dataset.
        var rule = support.createRule(
                userBId,
                userBDatasetId,
                "FOREIGN_KEY",
                "email",
                Map.of("refDatasetId", userBReferenceDatasetId, "refColumn", "email"));

        // Simulate a stored-rule tampering/corruption scenario. The service must
        // re-check reference ownership during run preparation, not trust the
        // fact that a valid rule record already exists.
        String foreignReferenceConfig = "{\"refDatasetId\":" + userADatasetId
                + ",\"refColumn\":\"email\"}";
        jdbcTemplate.update(
                "UPDATE rules SET rule_config = ? WHERE id = ? AND dataset_id = ?",
                foreignReferenceConfig,
                rule.id(),
                userBDatasetId);

        int before = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM runs WHERE dataset_id = ?",
                Integer.class,
                userBDatasetId);
        Cookie csrf = support.obtainCsrfCookie(userBSession);

        mockMvc.perform(post("/api/datasets/{datasetId}/runs", userBDatasetId)
                        .session(userBSession)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        int after = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM runs WHERE dataset_id = ?",
                Integer.class,
                userBDatasetId);
        assertEquals(before, after,
                "A run must not be created when a stored FK rule points to another user's dataset");
    }

    @Test
    void datasetListing_userBOnlySeesTheirOwnDatasets() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/datasets").session(userBSession))
                .andExpect(status().isOk())
                .andReturn();

        String response = result.getResponse().getContentAsString();
        assertTrue(response.contains("user-b-source.csv"));
        assertTrue(response.contains("user-b-reference.csv"));
        assertFalse(response.contains("user-a-source.csv"),
                "The non-ID dataset listing must not include userA's dataset");
    }

    private void assertNoUserADataWasReturned(MvcResult result) throws Exception {
        String body = result.getResponse().getContentAsString();
        assertFalse(body.contains(userAEmail), "The response must not disclose userA's email");
        assertFalse(body.contains("user-a-source.csv"), "The response must not disclose userA's filename");
        assertFalse(body.contains("valid-a@example.test"), "The response must not disclose userA's cell values");
    }
}
