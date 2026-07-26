package com.wandermate.api.repository;
import com.wandermate.api.domain.RoutePlanEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface RoutePlanRepository extends JpaRepository<RoutePlanEntity, UUID> {
    List<RoutePlanEntity> findByTripDayIdOrderByPlanVersionDesc(UUID tripDayId);
}
