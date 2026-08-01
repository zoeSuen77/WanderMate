package com.wandermate.api.repository;

import com.wandermate.api.domain.ChangeProposalEntity;
import com.wandermate.api.domain.ChangeProposalEntity.ProposalStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface ChangeProposalRepository extends JpaRepository<ChangeProposalEntity, UUID> {
    List<ChangeProposalEntity> findByTripIdAndStatusOrderByCreatedAtDesc(UUID tripId, ProposalStatus status);
    Optional<ChangeProposalEntity> findByAgentRunId(UUID agentRunId);
}
