package com.wandermate.api.dto;

import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class KnowledgeDtos {
    private KnowledgeDtos() {}

    public record ImportKnowledgeDocumentRequest(
        @NotBlank @Size(max = 255) String fileName,
        @Size(max = 255) String title,
        @NotBlank @Pattern(regexp = "text/(plain|markdown)") String mediaType,
        @NotBlank @Size(max = 200_000) String content
    ) {}

    public record KnowledgeDocumentResponse(
        UUID id, UUID tripId, String fileName, String title, String mediaType,
        int characterCount, OffsetDateTime createdAt
    ) {}

    public record KnowledgeSearchRequest(
        @NotNull UUID tripId,
        @NotBlank @Size(max = 500) String query,
        @Min(1) @Max(10) int limit
    ) {}

    public record KnowledgeSnippetResponse(
        UUID documentId, String fileName, String chunkId, String section,
        String text, double retrievalScore, String source
    ) {}

    public record KnowledgeSearchResponse(
        UUID tripId, String query, List<KnowledgeSnippetResponse> snippets, String source
    ) {}
}
