package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity @Table(name = "trip")
public class TripEntity {
    @Id public UUID id;
    @Column(nullable = false) public UUID userId;
    @Column(nullable = false) public String city;
    @Column(nullable = false) public String country;
    @Column(nullable = false) public String title;
    @Column(nullable = false) public LocalDate startDate;
    @Column(nullable = false) public int dayCount;
    @Column(nullable = false) public long budgetAmount;
    @Column(nullable = false) public String currency;
    @Column(nullable = false) public String pace;
    @Column(nullable = false) public int travelerCount;
    @Column(length = 1000) public String interestTags;
    @Column(length = 2000) public String specialRequirements;
    @Column(nullable = false) public String status;
    @Column(nullable = false) public String tone;
    @Version public long version;
    @Column(nullable = false) public boolean deleted;
    @Column(nullable = false) public OffsetDateTime createdAt;
    @Column(nullable = false) public OffsetDateTime updatedAt;
    protected TripEntity() {}
    public TripEntity(UUID userId) {
        this.id = UUID.randomUUID(); this.userId = userId; this.currency = "CNY"; this.status = "PLANNING";
        this.pace = "BALANCED"; this.tone = "#476b63"; this.createdAt = OffsetDateTime.now(); this.updatedAt = createdAt;
    }
    @PreUpdate void touch() { updatedAt = OffsetDateTime.now(); }
}
