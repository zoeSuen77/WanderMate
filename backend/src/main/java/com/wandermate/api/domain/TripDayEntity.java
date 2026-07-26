package com.wandermate.api.domain;

import jakarta.persistence.*;
import java.time.*;
import java.util.UUID;

@Entity @Table(name = "trip_day", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"trip_id", "day_number"}), @UniqueConstraint(columnNames = {"trip_id", "trip_date"})
})
public class TripDayEntity {
    @Id public UUID id;
    @Column(name = "trip_id", nullable = false) public UUID tripId;
    @Column(name = "trip_city_id") public UUID tripCityId;
    @Column(name = "day_number", nullable = false) public int dayNumber;
    @Column(name = "trip_date", nullable = false) public LocalDate date;
    @Column(nullable = false) public String title;
    @Column(nullable = false) public LocalTime availableFrom;
    @Column(nullable = false) public LocalTime availableUntil;
    public UUID activeRoutePlanId;
    public TripDayEntity() {}
}
