package com.wandermate.api.repository;
import com.wandermate.api.domain.TripItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TripItemRepository extends JpaRepository<TripItemEntity, UUID> {
    List<TripItemEntity> findByTripDayIdOrderBySortOrder(UUID tripDayId);
    Optional<TripItemEntity> findByIdAndTripDayId(UUID id, UUID tripDayId);
    void deleteByTripDayId(UUID tripDayId);
}
