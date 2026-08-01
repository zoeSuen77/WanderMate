package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "agent_run", indexes = {
    @Index(name = "idx_agent_run_conversation_started", columnList = "conversation_id,started_at"),
    @Index(name = "idx_agent_run_trip_status", columnList = "trip_id,status")
})
public class AgentRunEntity {
    public enum TaskType { SIMPLE_TOOL, ITINERARY_GENERATION, CROSS_DAY_ADJUSTMENT, BUDGET_REPLAN }
    public enum RunStatus { PENDING, RUNNING, WAITING_CONFIRMATION, COMPLETED, FAILED, CANCELLED }
    public enum Stage {
        DIRECT_TOOL, CONTEXT_LOADING, REQUIREMENT_PARSING, PLACE_RETRIEVAL, CANDIDATE_GENERATION,
        ROUTE_CALCULATION, CONSTRAINT_VALIDATION, PROPOSAL_GENERATION, HUMAN_CONFIRMATION, COMPLETED
    }

    @Id public UUID id;
    @Column(name = "conversation_id", nullable = false) public UUID conversationId;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(name = "base_trip_version", nullable = false) public long baseTripVersion;
    @Enumerated(EnumType.STRING) @Column(name = "task_type", nullable = false, length = 40) public TaskType taskType;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 40) public RunStatus status;
    @Enumerated(EnumType.STRING) @Column(name = "current_stage", nullable = false, length = 40) public Stage currentStage;
    @Column(name = "started_at", nullable = false) public OffsetDateTime startedAt;
    @Column(name = "completed_at") public OffsetDateTime completedAt;
    @Column(name = "error_code", length = 100) public String errorCode;
    @Column(name = "trace_id", nullable = false, length = 128) public String traceId;

    protected AgentRunEntity() {}

    public AgentRunEntity(UUID conversationId, UUID tripId, long baseTripVersion, TaskType taskType, String traceId) {
        this.id = UUID.randomUUID();
        this.conversationId = conversationId;
        this.tripId = tripId;
        this.baseTripVersion = baseTripVersion;
        this.taskType = taskType;
        this.status = RunStatus.PENDING;
        this.currentStage = taskType == TaskType.SIMPLE_TOOL ? Stage.DIRECT_TOOL : Stage.CONTEXT_LOADING;
        this.startedAt = OffsetDateTime.now();
        this.traceId = traceId;
    }
}
