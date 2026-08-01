package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "proposal_operation", indexes = {
    @Index(name = "idx_proposal_operation_proposal", columnList = "proposal_id")
}, uniqueConstraints = @UniqueConstraint(
    name = "uk_proposal_operation_order", columnNames = {"proposal_id", "sort_order"}
))
public class ProposalOperationEntity {
    public enum OperationType { ADD_ITEM, UPDATE_ITEM, MOVE_ITEM, DELETE_ITEM, REORDER_ITEMS, UPDATE_TRIP, UPDATE_DAY }
    public enum TargetEntityType { TRIP, TRIP_DAY, TRIP_ITEM, PLACE }

    @Id public UUID id;
    @Column(name = "proposal_id", nullable = false) public UUID proposalId;
    @Column(name = "sort_order", nullable = false) public int sortOrder;
    @Enumerated(EnumType.STRING) @Column(name = "operation_type", nullable = false, length = 40) public OperationType operationType;
    @Enumerated(EnumType.STRING) @Column(name = "target_entity_type", nullable = false, length = 40) public TargetEntityType targetEntityType;
    @Column(name = "target_entity_id") public UUID targetEntityId;
    @Column(name = "before_json", length = 16000) public String beforeJson;
    @Column(name = "after_json", length = 16000) public String afterJson;

    protected ProposalOperationEntity() {}

    public ProposalOperationEntity(UUID proposalId, int sortOrder, OperationType operationType,
                                   TargetEntityType targetEntityType, UUID targetEntityId) {
        this.id = UUID.randomUUID();
        this.proposalId = proposalId;
        this.sortOrder = sortOrder;
        this.operationType = operationType;
        this.targetEntityType = targetEntityType;
        this.targetEntityId = targetEntityId;
    }
}
