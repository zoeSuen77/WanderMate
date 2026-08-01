package com.wandermate.api.repository;

import com.wandermate.api.domain.ConversationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface ConversationRepository extends JpaRepository<ConversationEntity, UUID> {
    List<ConversationEntity> findByUserIdAndTripIdOrderByUpdatedAtDesc(UUID userId, UUID tripId);
}
