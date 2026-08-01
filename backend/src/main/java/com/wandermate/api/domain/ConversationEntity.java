package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "conversation", indexes = {
    @Index(name = "idx_conversation_user_trip", columnList = "user_id,trip_id"),
    @Index(name = "idx_conversation_trip_updated", columnList = "trip_id,updated_at")
})
public class ConversationEntity {
    @Id public UUID id;
    @Column(name = "user_id", nullable = false) public UUID userId;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(nullable = false, length = 2000) public String summary;
    @Column(name = "created_at", nullable = false) public OffsetDateTime createdAt;
    @Column(name = "updated_at", nullable = false) public OffsetDateTime updatedAt;

    protected ConversationEntity() {}

    public ConversationEntity(UUID userId, UUID tripId) {
        this.id = UUID.randomUUID();
        this.userId = userId;
        this.tripId = tripId;
        this.summary = "";
        this.createdAt = OffsetDateTime.now();
        this.updatedAt = createdAt;
    }

    @PreUpdate
    void touch() {
        updatedAt = OffsetDateTime.now();
    }
}
