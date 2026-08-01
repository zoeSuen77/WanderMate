package com.wandermate.api;

import com.wandermate.api.domain.*;
import com.wandermate.api.domain.AgentRunEntity.TaskType;
import com.wandermate.api.domain.AuditEventEntity.ActorType;
import com.wandermate.api.domain.AuditEventEntity.EventType;
import com.wandermate.api.domain.ChangeProposalEntity.ProposalStatus;
import com.wandermate.api.domain.ProposalOperationEntity.OperationType;
import com.wandermate.api.domain.ProposalOperationEntity.TargetEntityType;
import com.wandermate.api.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class AgentPersistenceIntegrationTests {
    @Autowired ConversationRepository conversations;
    @Autowired AgentRunRepository runs;
    @Autowired ChangeProposalRepository proposals;
    @Autowired ProposalOperationRepository operations;
    @Autowired IdempotencyRecordRepository idempotencyRecords;
    @Autowired AuditEventRepository auditEvents;

    @Test
    void persistsAuditableProposalGraphWithoutWritingTripData() {
        UUID userId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();

        ConversationEntity conversation = conversations.save(new ConversationEntity(userId, tripId));
        AgentRunEntity run = runs.save(new AgentRunEntity(
            conversation.id, tripId, 12, TaskType.CROSS_DAY_ADJUSTMENT, "trace-test-001"
        ));
        ChangeProposalEntity proposal = new ChangeProposalEntity(
            run.id, tripId, 12, "把下午地点移动到第二天", "a".repeat(64)
        );
        proposal.budgetDeltaMinor = -12_000;
        proposal.constraintReportJson = "{\"valid\":true}";
        proposals.save(proposal);

        ProposalOperationEntity operation = new ProposalOperationEntity(
            proposal.id, 0, OperationType.MOVE_ITEM, TargetEntityType.TRIP_ITEM, itemId
        );
        operation.beforeJson = "{\"day\":1}";
        operation.afterJson = "{\"day\":2}";
        operations.save(operation);

        IdempotencyRecordEntity idempotency = new IdempotencyRecordEntity(
            "confirm-test-001", userId, tripId, "b".repeat(64), OffsetDateTime.now().plusHours(24)
        );
        idempotencyRecords.save(idempotency);
        auditEvents.save(new AuditEventEntity(
            tripId, 12, 13, ActorType.USER, userId.toString(), proposal.id,
            EventType.PROPOSAL_APPLIED, "用户确认并应用提案"
        ));

        assertThat(conversations.findByUserIdAndTripIdOrderByUpdatedAtDesc(userId, tripId))
            .extracting(value -> value.id).containsExactly(conversation.id);
        assertThat(runs.findByConversationIdOrderByStartedAtDesc(conversation.id))
            .extracting(value -> value.id).containsExactly(run.id);
        assertThat(proposals.findByTripIdAndStatusOrderByCreatedAtDesc(tripId, ProposalStatus.PENDING_CONFIRMATION))
            .extracting(value -> value.id).containsExactly(proposal.id);
        assertThat(operations.findByProposalIdOrderBySortOrder(proposal.id))
            .extracting(value -> value.operationType).containsExactly(OperationType.MOVE_ITEM);
        assertThat(idempotencyRecords.findByIdempotencyKeyAndUserId("confirm-test-001", userId))
            .get().extracting(value -> value.requestHash).isEqualTo("b".repeat(64));
        assertThat(auditEvents.findByTripIdOrderByCreatedAtDesc(tripId))
            .extracting(value -> value.tripVersionAfter).containsExactly(13L);

        assertThat(AgentRunEntity.class.getDeclaredFields())
            .extracting(java.lang.reflect.Field::getName)
            .doesNotContain("chainOfThought", "prompt", "rawModelOutput");
    }

    @Test
    void enforcesOneRecordPerIdempotencyKey() {
        UUID userId = UUID.randomUUID();
        UUID tripId = UUID.randomUUID();
        OffsetDateTime expiresAt = OffsetDateTime.now().plusHours(24);
        idempotencyRecords.saveAndFlush(new IdempotencyRecordEntity(
            "same-key", userId, tripId, "c".repeat(64), expiresAt
        ));

        assertThatThrownBy(() -> idempotencyRecords.saveAndFlush(new IdempotencyRecordEntity(
            "same-key", userId, tripId, "d".repeat(64), expiresAt
        ))).isInstanceOf(DataIntegrityViolationException.class);
    }
}
