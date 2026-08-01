package com.wandermate.api.dto;

import com.wandermate.api.dto.TripDtos.PlannerResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class InternalAgentDtos {
    private InternalAgentDtos() {}

    public record AgentContextResponse(PlannerResponse itinerary, BudgetSummary budget,
        ConstraintReport constraints, String source, OffsetDateTime generatedAt) {}

    public record Amount(long amount, String currency) {}

    public record BudgetSummary(UUID tripId, long tripVersion, Amount budget, Amount plannedActivityCost,
        Amount plannedTransportCost, Amount plannedTotalCost, Amount remaining, boolean exceeded,
        int ignoredCurrencyItemCount) {}

    public record ConstraintCheckRequest(@NotNull UUID tripId) {}

    public record ConstraintReport(UUID tripId, long tripVersion, boolean valid,
        List<ConstraintIssue> issues, List<UUID> lockedItemIds, String source, OffsetDateTime checkedAt) {}

    public record ConstraintIssue(String code, String severity, UUID dayId,
        List<UUID> itemIds, String message) {}

    public record PlaceSearchRequest(
        @NotBlank String city,
        @NotBlank String keyword,
        String category
    ) {}

    public record RouteCalculateRequest(
        @NotNull @Valid MapDtos.MapPoint origin,
        @NotNull @Valid MapDtos.MapPoint destination,
        @NotBlank String mode,
        String city
    ) {
        public MapDtos.MapRouteRequest toMapRequest() {
            return new MapDtos.MapRouteRequest(origin, destination, mode, city);
        }
    }
}
