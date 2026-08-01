package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "change_proposal", indexes = {
    @Index(name = "idx_change_proposal_trip_status", columnList = "trip_id,status"),
    @Index(name = "idx_change_proposal_created", columnList = "created_at")
}, uniqueConstraints = @UniqueConstraint(name = "uk_change_proposal_agent_run", columnNames = "agent_run_id"))
public class ChangeProposalEntity {
    public enum ProposalStatus {
        PENDING_CONFIRMATION, REJECTED, SUPERSEDED, APPLIED, CONFLICTED, EXPIRED
    }

    @Id public UUID id;
    @Column(name = "agent_run_id", nullable = false) public UUID agentRunId;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(name = "base_trip_version", nullable = false) public long baseTripVersion;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 40) public ProposalStatus status;
    @Column(nullable = false, length = 2000) public String summary;
    @Column(name = "budget_delta_minor", nullable = false) public long budgetDeltaMinor;
    @Column(name = "route_delta_json", nullable = false, length = 16000) public String routeDeltaJson;
    @Column(name = "constraint_report_json", nullable = false, length = 16000) public String constraintReportJson;
    @Column(name = "proposal_hash", nullable = false, length = 64) public String proposalHash;
    @Column(name = "created_at", nullable = false) public OffsetDateTime createdAt;
    @Column(name = "decided_at") public OffsetDateTime decidedAt;
    @Column(name = "applied_at") public OffsetDateTime appliedAt;
    @Version public long version;

    protected ChangeProposalEntity() {}

    public ChangeProposalEntity(UUID agentRunId, UUID tripId, long baseTripVersion, String summary, String proposalHash) {
        this.id = UUID.randomUUID();
        this.agentRunId = agentRunId;
        this.tripId = tripId;
        this.baseTripVersion = baseTripVersion;
        this.status = ProposalStatus.PENDING_CONFIRMATION;
        this.summary = summary;
        this.budgetDeltaMinor = 0;
        this.routeDeltaJson = "{}";
        this.constraintReportJson = "{}";
        this.proposalHash = proposalHash;
        this.createdAt = OffsetDateTime.now();
    }
}
