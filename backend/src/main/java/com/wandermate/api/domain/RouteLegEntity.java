package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.util.UUID;

@Entity @Table(name = "route_leg")
public class RouteLegEntity {
    @Id public UUID id;
    @Column(name = "route_plan_id", nullable = false) public UUID routePlanId;
    @Column(nullable = false) public UUID fromItemId;
    @Column(nullable = false) public UUID toItemId;
    @Column(nullable = false) public String mode;
    public int durationMinutes;
    public int distanceMeters;
    @Column(length = 8000) public String polyline;
    @Column(nullable = false) public int sortOrder;
    public RouteLegEntity() {}
}
