package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "audit_event", indexes = {
    @Index(name = "idx_audit_event_trip_created", columnList = "trip_id,created_at"),
    @Index(name = "idx_audit_event_proposal", columnList = "proposal_id")
})
public class AuditEventEntity {
    public enum ActorType { USER, AGENT, SYSTEM }
    public enum EventType {
        PROPOSAL_APPLIED, PROPOSAL_REJECTED, PROPOSAL_CONFLICTED,
        RUN_CANCELLED, TOOL_WRITE, ROUTE_REACTIVATED
    }

    @Id public UUID id;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(name = "trip_version_before", nullable = false) public long tripVersionBefore;
    @Column(name = "trip_version_after", nullable = false) public long tripVersionAfter;
    @Enumerated(EnumType.STRING) @Column(name = "actor_type", nullable = false, length = 20) public ActorType actorType;
    @Column(name = "actor_id", nullable = false, length = 128) public String actorId;
    @Column(name = "proposal_id") public UUID proposalId;
    @Enumerated(EnumType.STRING) @Column(name = "event_type", nullable = false, length = 40) public EventType eventType;
    @Column(nullable = false, length = 2000) public String summary;
    @Column(name = "created_at", nullable = false) public OffsetDateTime createdAt;

    protected AuditEventEntity() {}

    public AuditEventEntity(UUID tripId, long tripVersionBefore, long tripVersionAfter,
                            ActorType actorType, String actorId, UUID proposalId,
                            EventType eventType, String summary) {
        this.id = UUID.randomUUID();
        this.tripId = tripId;
        this.tripVersionBefore = tripVersionBefore;
        this.tripVersionAfter = tripVersionAfter;
        this.actorType = actorType;
        this.actorId = actorId;
        this.proposalId = proposalId;
        this.eventType = eventType;
        this.summary = summary;
        this.createdAt = OffsetDateTime.now();
    }
}
