package com.wandermate.api.repository;

import com.wandermate.api.domain.AgentRunEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface AgentRunRepository extends JpaRepository<AgentRunEntity, UUID> {
    List<AgentRunEntity> findByConversationIdOrderByStartedAtDesc(UUID conversationId);
}
