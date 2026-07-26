package com.wandermate.api.repository;
import com.wandermate.api.domain.TripCityEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TripCityRepository extends JpaRepository<TripCityEntity, UUID> {
    List<TripCityEntity> findByTripIdOrderBySortOrder(UUID tripId);
    void deleteByTripId(UUID tripId);
}
