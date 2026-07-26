package com.wandermate.api.repository;
import com.wandermate.api.domain.TripEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface TripRepository extends JpaRepository<TripEntity, UUID> {
    List<TripEntity> findByUserIdAndDeletedFalseOrderByStartDateAsc(UUID userId);
}
