package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity @Table(name = "app_user")
public class UserEntity {
    @Id public UUID id;
    @Column(nullable = false, unique = true) public String email;
    @Column(nullable = false) public String displayName;
    public String avatarUrl;
    @Column(nullable = false) public OffsetDateTime createdAt;
    protected UserEntity() {}
    public UserEntity(UUID id, String email, String displayName) {
        this.id = id; this.email = email; this.displayName = displayName; this.createdAt = OffsetDateTime.now();
    }
}
