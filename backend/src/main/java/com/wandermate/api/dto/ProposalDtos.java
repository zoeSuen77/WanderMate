package com.wandermate.api.dto;

import com.wandermate.api.dto.TripDtos.CreateItemRequest;
import com.wandermate.api.dto.TripDtos.PlannerResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class ProposalDtos {
    private ProposalDtos() {}

    public record CreateSimpleProposalRequest(
        @NotBlank String operationType,
        long baseTripVersion,
        @NotBlank String summary,
        UUID itemId,
        UUID sourceDayId,
        UUID targetDayId,
        @Min(0) Integer sortOrder,
        LocalTime startTime,
        @Valid CreateItemRequest item
    ) {}

    public record FullItineraryItemRequest(
        @NotNull UUID targetDayId,
        @NotNull @Valid CreateItemRequest item
    ) {}

    public record CreateFullItineraryProposalRequest(
        long baseTripVersion,
        @NotBlank String summary,
        @NotEmpty @Size(max = 42) List<@Valid FullItineraryItemRequest> items,
        JsonNode routeDelta,
        @NotNull JsonNode constraintReport
    ) {}

    public record CrossDayMoveRequest(
        @NotNull UUID itemId,
        @NotNull UUID sourceDayId,
        @NotNull UUID targetDayId,
        @Min(0) int sortOrder,
        @NotNull LocalTime startTime
    ) {}

    public record CreateCrossDayProposalRequest(
        long baseTripVersion,
        @NotBlank String summary,
        @NotEmpty @Size(max = 42) List<@Valid CrossDayMoveRequest> moves,
        JsonNode routeDelta,
        @NotNull JsonNode constraintReport
    ) {}

    public record BudgetRemovalRequest(
        @NotNull UUID itemId,
        @NotNull UUID sourceDayId,
        @NotBlank String reason
    ) {}

    public record CreateBudgetReplanProposalRequest(
        long baseTripVersion,
        @Min(0) long targetBudgetMinor,
        @NotBlank String summary,
        @NotEmpty @Size(max = 42) List<@Valid BudgetRemovalRequest> removals,
        @NotNull JsonNode routeDelta,
        @NotNull JsonNode constraintReport
    ) {}

    public record ProposalOperationResponse(
        String operationType,
        UUID itemId,
        UUID sourceDayId,
        UUID targetDayId,
        JsonNode before,
        JsonNode after
    ) {}

    public record SimpleProposalResponse(
        UUID id,
        UUID tripId,
        long baseTripVersion,
        String status,
        String summary,
        long budgetDeltaMinor,
        JsonNode constraintReport,
        List<ProposalOperationResponse> operations,
        OffsetDateTime createdAt,
        OffsetDateTime decidedAt,
        OffsetDateTime appliedAt
    ) {}

    public record ProposalDecisionResponse(SimpleProposalResponse proposal, PlannerResponse planner) {}
}
