package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;

@Entity @Table(name = "trip_city", uniqueConstraints = @UniqueConstraint(columnNames = {"trip_id", "sort_order"}))
public class TripCityEntity {
    @Id public UUID id;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(nullable = false) public String cityName;
    @Column(nullable = false) public String countryCode;
    @Column(nullable = false) public LocalDate arrivalDate;
    @Column(nullable = false) public LocalDate departureDate;
    @Column(name = "sort_order", nullable = false) public int sortOrder;
    public TripCityEntity() {}
}
