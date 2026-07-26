package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity @Table(name = "place")
public class PlaceEntity {
    @Id public UUID id;
    @Column(nullable = false) public UUID userId;
    @Column(nullable = false) public String name;
    public String englishName;
    @Column(nullable = false) public String category;
    public String address;
    public Double latitude;
    public Double longitude;
    public String provider;
    public String providerPlaceId;
    @Column(nullable = false) public OffsetDateTime createdAt;
    public PlaceEntity() {}
}
