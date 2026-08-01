package com.wandermate.api.controller;

import com.wandermate.api.dto.AssistantDtos.AssistantQueryRequest;
import com.wandermate.api.service.AssistantGatewayService;
import com.wandermate.api.service.AssistantProposalService;
import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.ProposalDtos.*;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/assistant")
public class AssistantController {
    private final AssistantGatewayService service;
    private final AssistantProposalService proposals;

    public AssistantController(AssistantGatewayService service, AssistantProposalService proposals) {
        this.service = service; this.proposals = proposals;
    }

    @PostMapping(value = "/query", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter query(@PathVariable UUID tripId, @Valid @RequestBody AssistantQueryRequest request) {
        return service.stream(tripId, request);
    }
    @GetMapping("/proposals/{proposalId}")
    public ApiEnvelope<SimpleProposalResponse> proposal(@PathVariable UUID tripId, @PathVariable UUID proposalId) {
        return ApiEnvelope.of(proposals.get(tripId, proposalId));
    }

    @PostMapping("/proposals/{proposalId}/confirm")
    public ApiEnvelope<ProposalDecisionResponse> confirm(@PathVariable UUID tripId, @PathVariable UUID proposalId,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {
        return ApiEnvelope.of(proposals.confirm(tripId, proposalId, idempotencyKey));
    }

    @PostMapping("/proposals/{proposalId}/reject")
    public ApiEnvelope<ProposalDecisionResponse> reject(@PathVariable UUID tripId, @PathVariable UUID proposalId) {
        return ApiEnvelope.of(proposals.reject(tripId, proposalId));
    }
}
