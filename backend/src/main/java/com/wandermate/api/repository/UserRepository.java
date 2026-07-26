package com.wandermate.api.repository;
import com.wandermate.api.domain.UserEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface UserRepository extends JpaRepository<UserEntity, UUID> {}
