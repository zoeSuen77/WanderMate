package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "idempotency_record", indexes = {
    @Index(name = "idx_idempotency_trip_created", columnList = "trip_id,created_at"),
    @Index(name = "idx_idempotency_expires", columnList = "expires_at")
})
public class IdempotencyRecordEntity {
    public enum IdempotencyStatus { PROCESSING, COMPLETED, FAILED }

    @Id @Column(name = "idempotency_key", length = 128) public String idempotencyKey;
    @Column(name = "user_id", nullable = false) public UUID userId;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(name = "request_hash", nullable = false, length = 64) public String requestHash;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 20) public IdempotencyStatus status;
    @Column(name = "response_snapshot", length = 16000) public String responseSnapshot;
    @Column(name = "created_at", nullable = false) public OffsetDateTime createdAt;
    @Column(name = "expires_at", nullable = false) public OffsetDateTime expiresAt;
    @Version public Long version;

    protected IdempotencyRecordEntity() {}

    public IdempotencyRecordEntity(String idempotencyKey, UUID userId, UUID tripId,
                                   String requestHash, OffsetDateTime expiresAt) {
        this.idempotencyKey = idempotencyKey;
        this.userId = userId;
        this.tripId = tripId;
        this.requestHash = requestHash;
        this.status = IdempotencyStatus.PROCESSING;
        this.createdAt = OffsetDateTime.now();
        this.expiresAt = expiresAt;
    }
}
