package com.wandermate.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "wandermate.agent.rag-enabled=false")
@AutoConfigureMockMvc
class KnowledgeDisabledIntegrationTests {
    @Autowired MockMvc mvc;

    @Test
    void keeps_knowledge_endpoints_closed_by_default() throws Exception {
        mvc.perform(get("/api/v1/trips/00000000-0000-4000-8000-000000000099/knowledge/documents"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.error.code").value("RAG_DISABLED"));
    }
}
