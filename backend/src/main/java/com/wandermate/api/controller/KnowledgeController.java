package com.wandermate.api.controller;

import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.KnowledgeDtos.*;
import com.wandermate.api.service.KnowledgeService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/trips/{tripId}/knowledge/documents")
public class KnowledgeController {
    private final KnowledgeService service;

    public KnowledgeController(KnowledgeService service) { this.service = service; }

    @PostMapping
    public ApiEnvelope<KnowledgeDocumentResponse> importDocument(@PathVariable UUID tripId,
            @Valid @RequestBody ImportKnowledgeDocumentRequest request) {
        return ApiEnvelope.of(service.importDocument(tripId, request));
    }

    @GetMapping
    public ApiEnvelope<List<KnowledgeDocumentResponse>> list(@PathVariable UUID tripId) {
        return ApiEnvelope.of(service.list(tripId));
    }

    @DeleteMapping("/{documentId}")
    public ApiEnvelope<Boolean> delete(@PathVariable UUID tripId, @PathVariable UUID documentId) {
        service.delete(tripId, documentId);
        return ApiEnvelope.of(Boolean.TRUE);
    }
}
