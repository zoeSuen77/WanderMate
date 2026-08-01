package com.wandermate.api;

import com.wandermate.api.dto.AssistantDtos.AgentTaskResponse;
import com.wandermate.api.dto.AssistantDtos.AgentToolTrace;
import com.wandermate.api.dto.TripDtos.CityRequest;
import com.wandermate.api.dto.TripDtos.CreateTripRequest;
import com.wandermate.api.dto.TripDtos.Money;
import com.wandermate.api.dto.TripDtos.TripResponse;
import com.wandermate.api.service.AgentServiceClient;
import com.wandermate.api.service.TripService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "wandermate.agent.enabled=true")
@AutoConfigureMockMvc
class AssistantGatewayIntegrationTests {
    @Autowired MockMvc mvc;
    @Autowired TripService trips;
    @MockitoBean AgentServiceClient agent;

    @Test
    void proxies_simple_task_as_named_sse_events_without_writing_trip() throws Exception {
        LocalDate start = LocalDate.of(2027, 2, 1);
        TripResponse trip = trips.create(new CreateTripRequest(
            "SSE 测试", start, 1, new Money(500_000, "CNY"), "BALANCED", 1,
            List.of(), "", List.of(new CityRequest("重庆", "CN", start, start, 1))
        ));
        long versionBefore = trips.get(trip.id()).version();
        when(agent.execute(any())).thenReturn(new AgentTaskResponse(
            UUID.fromString("00000000-0000-4000-8000-000000000088"),
            "BUDGET", "COMPLETED", "预算还剩 1800.00 CNY。", null, "BUSINESS_DATABASE",
            List.of(new AgentToolTrace("summarize_budget", "COMPLETED", "BUSINESS_DATABASE", null))
        ));

        MvcResult initial = mvc.perform(post("/api/v1/trips/{tripId}/assistant/query", trip.id())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .content("{\"message\":\"预算还剩多少\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();

        mvc.perform(asyncDispatch(initial))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:run.started")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:tool.completed")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:assistant.delta")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("event:run.completed")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("1800.00 CNY")));

        org.assertj.core.api.Assertions.assertThat(trips.get(trip.id()).version()).isEqualTo(versionBefore);
    }

    @Test
    void labels_complex_graph_draft_without_writing_trip() throws Exception {
        LocalDate start = LocalDate.of(2027, 2, 2);
        TripResponse trip = trips.create(new CreateTripRequest(
            "Graph SSE 测试", start, 1, new Money(500_000, "CNY"), "BALANCED", 1,
            List.of(), "", List.of(new CityRequest("重庆", "CN", start, start, 1))
        ));
        long versionBefore = trips.get(trip.id()).version();
        when(agent.execute(any())).thenReturn(new AgentTaskResponse(
            UUID.fromString("00000000-0000-4000-8000-000000000089"),
            "COMPLEX_PLANNING", "DRAFT_READY", "八节点草案已保存。", null,
            "LANGGRAPH_CHECKPOINT", List.of(new AgentToolTrace(
                "run_planning_graph", "COMPLETED", "LANGGRAPH_CHECKPOINT", null
            ))
        ));

        MvcResult initial = mvc.perform(post("/api/v1/trips/{tripId}/assistant/query", trip.id())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .content("{\"message\":\"重新规划完整行程\"}"))
            .andExpect(request().asyncStarted())
            .andReturn();

        mvc.perform(asyncDispatch(initial))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("RUN_COMPLEX_GRAPH")))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("DRAFT_READY")));

        org.assertj.core.api.Assertions.assertThat(trips.get(trip.id()).version()).isEqualTo(versionBefore);
    }
}
