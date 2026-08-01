package com.wandermate.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "wandermate.agent.internal-token=")
@AutoConfigureMockMvc
class AgentInternalTokenDisabledIntegrationTests {
    @Autowired MockMvc mvc;

    @Test
    void keepsInternalEndpointsClosedWhenTokenIsNotConfigured() throws Exception {
        mvc.perform(get("/internal/v1/agent/trips/00000000-0000-4000-8000-000000000099/context"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error.code").value("AGENT_INTERNAL_TOKEN_NOT_CONFIGURED"));

        mvc.perform(get("/api/v1/trips"))
            .andExpect(status().isOk());
    }
}
