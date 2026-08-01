package com.wandermate.api.repository;

import com.wandermate.api.domain.ProposalOperationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface ProposalOperationRepository extends JpaRepository<ProposalOperationEntity, UUID> {
    List<ProposalOperationEntity> findByProposalIdOrderBySortOrder(UUID proposalId);
}
