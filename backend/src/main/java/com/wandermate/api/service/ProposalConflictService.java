package com.wandermate.api.service;

import com.wandermate.api.domain.AuditEventEntity;
import com.wandermate.api.domain.ChangeProposalEntity;
import com.wandermate.api.repository.AuditEventRepository;
import com.wandermate.api.repository.ChangeProposalRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class ProposalConflictService {
    private final ChangeProposalRepository proposals;
    private final AuditEventRepository audits;

    public ProposalConflictService(ChangeProposalRepository proposals, AuditEventRepository audits) {
        this.proposals = proposals; this.audits = audits;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID tripId, UUID proposalId, long version) {
        ChangeProposalEntity proposal = proposals.findById(proposalId).orElseThrow();
        proposal.status = ChangeProposalEntity.ProposalStatus.CONFLICTED;
        proposal.decidedAt = OffsetDateTime.now();
        proposals.save(proposal);
        audits.save(new AuditEventEntity(tripId, version, version, AuditEventEntity.ActorType.SYSTEM,
            "proposal-service", proposalId, AuditEventEntity.EventType.PROPOSAL_CONFLICTED,
            "提案基准版本与当前行程不一致"));
    }
}
