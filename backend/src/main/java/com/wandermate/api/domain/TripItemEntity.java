package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.LocalTime;
import java.util.UUID;

@Entity @Table(name = "trip_item", uniqueConstraints = @UniqueConstraint(columnNames = {"trip_day_id", "sort_order"}))
public class TripItemEntity {
    @Id public UUID id;
    @Column(name = "trip_day_id", nullable = false) public UUID tripDayId;
    @Column(name = "place_id") public UUID placeId;
    @Column(nullable = false) public String type;
    @Column(nullable = false) public LocalTime startTime;
    @Column(nullable = false) public int durationMinutes;
    @Column(nullable = false) public String priority;
    @Column(nullable = false) public long estimatedCost;
    @Column(nullable = false) public String currency;
    @Column(length = 2000) public String note;
    public String transportSuggestion;
    @Column(nullable = false) public boolean locked;
    @Column(nullable = false) public String status;
    @Column(name = "sort_order", nullable = false) public int sortOrder;
    public TripItemEntity() {}
}
