package com.wandermate.api.repository;
import com.wandermate.api.domain.RouteLegEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface RouteLegRepository extends JpaRepository<RouteLegEntity, UUID> {
    List<RouteLegEntity> findByRoutePlanIdOrderBySortOrder(UUID routePlanId);
    void deleteByRoutePlanId(UUID routePlanId);
}
