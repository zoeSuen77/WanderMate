package com.wandermate.api.repository;
import com.wandermate.api.domain.PlaceEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface PlaceRepository extends JpaRepository<PlaceEntity, UUID> {
    List<PlaceEntity> findTop20ByUserIdAndNameContainingIgnoreCaseOrderByName(UUID userId, String name);
}
