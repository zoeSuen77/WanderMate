package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity @Table(name = "route_plan", uniqueConstraints = @UniqueConstraint(columnNames = {"trip_day_id", "plan_version"}))
public class RoutePlanEntity {
    @Id public UUID id;
    @Column(name = "trip_day_id", nullable = false) public UUID tripDayId;
    @Column(name = "plan_version", nullable = false) public int planVersion;
    @Column(nullable = false) public String status;
    public int distanceMeters;
    public int travelMinutes;
    public int walkingMinutes;
    public long estimatedTransportCost;
    public String provider = "ESTIMATE";
    @Column(length = 4000) public String orderedItemIds;
    @Column(length = 2000) public String warnings;
    @Column(length = 64) public String inputSignature;
    @Column(nullable = false) public OffsetDateTime createdAt;
    public RoutePlanEntity() {}
}
