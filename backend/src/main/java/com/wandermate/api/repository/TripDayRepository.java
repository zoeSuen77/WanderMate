package com.wandermate.api.repository;
import com.wandermate.api.domain.TripDayEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TripDayRepository extends JpaRepository<TripDayEntity, UUID> {
    List<TripDayEntity> findByTripIdOrderByDayNumber(UUID tripId);
    Optional<TripDayEntity> findByIdAndTripId(UUID id, UUID tripId);
    void deleteByTripId(UUID tripId);
}
