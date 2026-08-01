package com.wandermate.api;

import com.wandermate.api.dto.MapDtos.MapPlaceResponse;
import com.wandermate.api.dto.MapDtos.MapRouteResponse;
import com.wandermate.api.service.MapService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "wandermate.agent.internal-token=test-agent-secret")
@AutoConfigureMockMvc
class AgentInternalMapToolIntegrationTests {
    @Autowired MockMvc mvc;
    @MockitoBean MapService maps;

    @Test
    void exposes_token_protected_place_and_route_tools() throws Exception {
        when(maps.search("重庆", "火锅", null)).thenReturn(List.of(
            new MapPlaceResponse("AMAP", "poi-1", "测试火锅店", "渝中区", "餐饮", 29.56, 106.55)
        ));
        when(maps.route(any())).thenReturn(
            new MapRouteResponse("AMAP", "TRANSIT", 28, 7600, "", List.of())
        );

        mvc.perform(post("/internal/v1/agent/places/search")
                .header("X-WanderMate-Agent-Token", "test-agent-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"city":"重庆","keyword":"火锅"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].name").value("测试火锅店"))
            .andExpect(jsonPath("$.data[0].provider").value("AMAP"));

        mvc.perform(post("/internal/v1/agent/routes/calculate")
                .header("X-WanderMate-Agent-Token", "test-agent-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "origin":{"latitude":29.56,"longitude":106.55},
                      "destination":{"latitude":29.58,"longitude":106.57},
                      "mode":"TRANSIT",
                      "city":"重庆"
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.durationMinutes").value(28));
    }
}
