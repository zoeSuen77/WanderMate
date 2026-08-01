package com.wandermate.api.repository;

import com.wandermate.api.domain.KnowledgeDocumentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocumentEntity, UUID> {
    List<KnowledgeDocumentEntity> findByUserIdAndTripIdOrderByCreatedAtDesc(UUID userId, UUID tripId);
    Optional<KnowledgeDocumentEntity> findByIdAndUserIdAndTripId(UUID id, UUID userId, UUID tripId);
    long countByUserIdAndTripId(UUID userId, UUID tripId);
}
