package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "knowledge_document", indexes = {
    @Index(name = "idx_knowledge_document_trip_created", columnList = "trip_id,created_at")
})
public class KnowledgeDocumentEntity {
    @Id public UUID id;
    @Column(name = "user_id", nullable = false) public UUID userId;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(name = "file_name", nullable = false, length = 255) public String fileName;
    @Column(nullable = false, length = 255) public String title;
    @Column(name = "media_type", nullable = false, length = 80) public String mediaType;
    @Lob @Column(nullable = false) public String content;
    @Column(name = "created_at", nullable = false) public OffsetDateTime createdAt;

    protected KnowledgeDocumentEntity() {}

    public KnowledgeDocumentEntity(UUID userId, UUID tripId, String fileName, String title,
            String mediaType, String content) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.tripId = tripId;
        this.fileName = fileName;
        this.title = title;
        this.mediaType = mediaType;
        this.content = content;
        this.createdAt = OffsetDateTime.now();
    }
}
