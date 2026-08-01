package com.wandermate.api.controller;

import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.InternalAgentDtos.*;
import com.wandermate.api.dto.MapDtos.MapPlaceResponse;
import com.wandermate.api.dto.MapDtos.MapRouteResponse;
import com.wandermate.api.service.AgentReadToolService;
import com.wandermate.api.service.AssistantProposalService;
import com.wandermate.api.dto.ProposalDtos.*;
import com.wandermate.api.dto.KnowledgeDtos.*;
import com.wandermate.api.service.KnowledgeService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/agent")
public class InternalAgentController {
    private final AgentReadToolService service;
    private final AssistantProposalService proposals;
    private final KnowledgeService knowledge;

    public InternalAgentController(AgentReadToolService service, AssistantProposalService proposals,
            KnowledgeService knowledge) {
        this.service = service; this.proposals = proposals; this.knowledge = knowledge;
    }

    @GetMapping("/trips/{tripId}/context")
    public ApiEnvelope<AgentContextResponse> context(@PathVariable UUID tripId) {
        return ApiEnvelope.of(service.context(tripId));
    }

    @GetMapping("/trips/{tripId}/budget")
    public ApiEnvelope<BudgetSummary> budget(@PathVariable UUID tripId) {
        return ApiEnvelope.of(service.budget(tripId));
    }

    @PostMapping("/constraints/check")
    public ApiEnvelope<ConstraintReport> constraints(@Valid @RequestBody ConstraintCheckRequest request) {
        return ApiEnvelope.of(service.constraints(request.tripId()));
    }

    @PostMapping("/places/search")
    public ApiEnvelope<List<MapPlaceResponse>> searchPlaces(@Valid @RequestBody PlaceSearchRequest request) {
        return ApiEnvelope.of(service.searchPlaces(request));
    }

    @PostMapping("/routes/calculate")
    public ApiEnvelope<MapRouteResponse> calculateRoute(@Valid @RequestBody RouteCalculateRequest request) {
        return ApiEnvelope.of(service.calculateRoute(request));
    }

    @PostMapping("/knowledge/search")
    public ApiEnvelope<KnowledgeSearchResponse> searchKnowledge(@Valid @RequestBody KnowledgeSearchRequest request) {
        return ApiEnvelope.of(knowledge.search(request));
    }
    @PostMapping("/trips/{tripId}/proposals")
    public ApiEnvelope<SimpleProposalResponse> createProposal(@PathVariable UUID tripId,
            @Valid @RequestBody CreateSimpleProposalRequest request) {
        return ApiEnvelope.of(proposals.create(tripId, request));
    }

    @PostMapping("/trips/{tripId}/full-itinerary-proposals")
    public ApiEnvelope<SimpleProposalResponse> createFullItineraryProposal(@PathVariable UUID tripId,
            @Valid @RequestBody CreateFullItineraryProposalRequest request) {
        return ApiEnvelope.of(proposals.createFullItinerary(tripId, request));
    }

    @PostMapping("/trips/{tripId}/cross-day-proposals")
    public ApiEnvelope<SimpleProposalResponse> createCrossDayProposal(@PathVariable UUID tripId,
            @Valid @RequestBody CreateCrossDayProposalRequest request) {
        return ApiEnvelope.of(proposals.createCrossDay(tripId, request));
    }

    @PostMapping("/trips/{tripId}/budget-replan-proposals")
    public ApiEnvelope<SimpleProposalResponse> createBudgetReplanProposal(@PathVariable UUID tripId,
            @Valid @RequestBody CreateBudgetReplanProposalRequest request) {
        return ApiEnvelope.of(proposals.createBudgetReplan(tripId, request));
    }
}
