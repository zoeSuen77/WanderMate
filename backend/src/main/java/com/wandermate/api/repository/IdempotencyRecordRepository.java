package com.wandermate.api.repository;

import com.wandermate.api.domain.IdempotencyRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface IdempotencyRecordRepository extends JpaRepository<IdempotencyRecordEntity, String> {
    Optional<IdempotencyRecordEntity> findByIdempotencyKeyAndUserId(String idempotencyKey, UUID userId);
}
