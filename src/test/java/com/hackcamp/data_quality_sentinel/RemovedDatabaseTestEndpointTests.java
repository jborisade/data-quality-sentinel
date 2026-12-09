package com.hackcamp.data_quality_sentinel;

import com.hackcamp.data_quality_sentinel.config.SecurityConfig;
import com.hackcamp.data_quality_sentinel.security.CurrentUserHelper;
import com.hackcamp.data_quality_sentinel.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Confirms the old database diagnostic URL is no longer mapped while the
 * application's normal /api/** authentication requirement remains active.
 */
@WebMvcTest(controllers = RemovedDatabaseTestEndpointTests.ProbeController.class)
@ActiveProfiles("test")
@Import(SecurityConfig.class)
class RemovedDatabaseTestEndpointTests {

    @Autowired
    private MockMvc mockMvc;

    // SecurityConfig needs AuthService for its login handlers. It is mocked so
    // this focused MVC test does not require a database connection.
    @MockitoBean
    private AuthService authService;

    // UploadExceptionHandler is included in the MVC slice and depends on this
    // helper. The removed endpoint test does not need to resolve a real user.
    @MockitoBean
    private CurrentUserHelper currentUserHelper;

    @Test
    void unauthenticatedRequestToRemovedDatabaseTestEndpointIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/database-test"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void authenticatedRequestToRemovedDatabaseTestEndpointIsNotFound() throws Exception {
        mockMvc.perform(get("/api/database-test").with(user("test-user")))
                .andExpect(status().isNotFound());
    }

    /** A harmless mapped endpoint keeps the MVC slice from scanning app controllers. */
    @RestController
    static class ProbeController {
        @GetMapping("/__test/probe")
        String probe() {
            return "ok";
        }
    }
}
