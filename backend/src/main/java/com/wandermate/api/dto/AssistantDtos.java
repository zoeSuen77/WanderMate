package com.wandermate.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

public final class AssistantDtos {
    private AssistantDtos() {}

    public record AssistantQueryRequest(
        @NotBlank @Size(max = 2000) String message,
        @Valid AssistantQueryContext context
    ) {}

    public record AssistantQueryContext(
        String city,
        UUID selectedDayId,
        UUID selectedItemId,
        GeoPoint routeOrigin,
        GeoPoint routeDestination,
        String travelMode
    ) {}

    public record GeoPoint(double latitude, double longitude) {}

    public record AgentTaskRequest(
        UUID tripId,
        String message,
        AssistantQueryContext context
    ) {}

    public record AgentToolTrace(
        String name,
        String status,
        String source,
        String detail
    ) {}

    public record AgentTaskResponse(
        UUID runId,
        String intent,
        String status,
        String answer,
        JsonNode data,
        String source,
        List<AgentToolTrace> toolCalls
    ) {}
}
