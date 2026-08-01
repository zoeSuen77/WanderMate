package com.wandermate.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "wandermate.agent.enabled=false")
@AutoConfigureMockMvc
class AssistantGatewayDisabledIntegrationTests {
    @Autowired MockMvc mvc;

    @Test
    void public_gateway_is_closed_by_default() throws Exception {
        mvc.perform(post("/api/v1/trips/00000000-0000-4000-8000-000000000099/assistant/query")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                .content("{\"message\":\"预算还剩多少\"}"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error.code").value("AGENT_DISABLED"));
    }
}
