package com.nexus.core;

import com.nexus.core.adapters.rest.WalkingSkeletonController;
import com.nexus.core.common.GlobalExceptionHandler;
import com.nexus.core.common.InternalAuthFilter;
import com.nexus.core.common.RequestContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InternalAuthFilterTests {

    private static final String TEST_SECRET = "test-secret-token";

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new WalkingSkeletonController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .addFilters(new InternalAuthFilter(TEST_SECRET))
                .build();
    }

    @Test
    void pingWithoutInternalTokenReturns401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/core/ping"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("UNAUTHORIZED"));
    }

    @Test
    void pingWithWrongInternalTokenReturns401Unauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/core/ping")
                        .header(RequestContext.HEADER_INTERNAL_TOKEN, "wrong-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("UNAUTHORIZED"));
    }

    @Test
    void pingWithValidInternalTokenReturns200() throws Exception {
        mockMvc.perform(get("/api/v1/core/ping")
                        .header(RequestContext.HEADER_INTERNAL_TOKEN, TEST_SECRET)
                        .header(RequestContext.HEADER_REQUEST_ID, "req-123")
                        .header(RequestContext.HEADER_USER_ID, "usr-456"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.service").value("bank-core-service"))
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.request_id").value("req-123"))
                .andExpect(jsonPath("$.user_id").value("usr-456"));
    }

    @Test
    void actuatorHealthBypassesInternalAuthFilter() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isNotFound());
    }
}
