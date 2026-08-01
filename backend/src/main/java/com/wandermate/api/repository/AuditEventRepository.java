package com.wandermate.api.repository;

import com.wandermate.api.domain.AuditEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface AuditEventRepository extends JpaRepository<AuditEventEntity, UUID> {
    List<AuditEventEntity> findByTripIdOrderByCreatedAtDesc(UUID tripId);
}
