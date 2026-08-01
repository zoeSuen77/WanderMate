package com.wandermate.api;

import com.wandermate.api.dto.InternalAgentDtos.BudgetSummary;
import com.wandermate.api.dto.InternalAgentDtos.ConstraintReport;
import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.service.AgentReadToolService;
import com.wandermate.api.service.TripService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "wandermate.agent.internal-token=test-agent-secret")
@AutoConfigureMockMvc
class AgentReadToolIntegrationTests {
    @Autowired TripService trips;
    @Autowired AgentReadToolService tools;
    @Autowired MockMvc mvc;

    @Test
    void protectsInternalEndpointsWithDedicatedToken() throws Exception {
        mvc.perform(get("/internal/v1/agent/trips/00000000-0000-4000-8000-000000000099/context"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error.code").value("AGENT_INTERNAL_UNAUTHORIZED"));

        mvc.perform(get("/internal/v1/agent/trips/00000000-0000-4000-8000-000000000099/context")
                .header("X-WanderMate-Agent-Token", "wrong-secret"))
            .andExpect(status().isUnauthorized());

        mvc.perform(get("/internal/v1/agent/trips/00000000-0000-4000-8000-000000000099/context")
                .header("X-WanderMate-Agent-Token", "test-agent-secret"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error.code").value("TRIP_NOT_FOUND"));
    }

    @Test
    void deterministicallySummarizesBudgetAndConstraintsWithoutWriting() throws Exception {
        LocalDate start = LocalDate.of(2027, 1, 1);
        TripResponse trip = trips.create(new CreateTripRequest(
            "内部工具测试", start, 1, new Money(10_000, "CNY"), "BALANCED", 1,
            List.of("人文"), "", List.of(new CityRequest("苏州", "CN", start, start, 1))
        ));
        DayResponse day = trips.planner(trip.id()).days().get(0);
        ItemResponse locked = trips.addItem(trip.id(), day.id(), new CreateItemRequest(
            new PlaceRequest("拙政园", "Humble Administrator's Garden", "ATTRACTION", "苏州", 31.324, 120.629),
            LocalTime.of(9, 0), 120, "MUST_GO", new Money(8_000, "CNY"), "", "", true, 0
        ));
        trips.addItem(trip.id(), day.id(), new CreateItemRequest(
            new PlaceRequest("苏州博物馆", "Suzhou Museum", "ATTRACTION", "苏州", 31.323, 120.627),
            LocalTime.of(10, 0), 90, "WANT_TO_GO", new Money(5_000, "CNY"), "", "", false, 1
        ));
        long versionBeforeRead = trips.get(trip.id()).version();

        BudgetSummary budget = tools.budget(trip.id());
        ConstraintReport constraints = tools.constraints(trip.id());

        assertThat(budget.plannedActivityCost().amount()).isEqualTo(13_000);
        assertThat(budget.plannedTransportCost().amount()).isZero();
        assertThat(budget.remaining().amount()).isEqualTo(-3_000);
        assertThat(budget.exceeded()).isTrue();
        assertThat(constraints.valid()).isFalse();
        assertThat(constraints.issues()).extracting(value -> value.code())
            .contains("BUDGET_EXCEEDED", "TIME_OVERLAP");
        assertThat(constraints.lockedItemIds()).containsExactly(locked.id());
        assertThat(trips.get(trip.id()).version()).isEqualTo(versionBeforeRead);

        mvc.perform(post("/internal/v1/agent/constraints/check")
                .header("X-WanderMate-Agent-Token", "test-agent-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"tripId\":\"" + trip.id() + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.valid").value(false))
            .andExpect(jsonPath("$.data.source").value("BUSINESS_DATABASE"));
    }
}
