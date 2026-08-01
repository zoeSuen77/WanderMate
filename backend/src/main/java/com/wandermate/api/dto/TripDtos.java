package com.wandermate.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class TripDtos {
    private TripDtos() {}

    public record Money(@PositiveOrZero long amount, @NotBlank String currency) {}
    public record CityRequest(@NotBlank String cityName, @NotBlank String countryCode,
                              @NotNull LocalDate arrivalDate, @NotNull LocalDate departureDate,
                              @Positive int sortOrder) {}
    public record CreateTripRequest(@NotBlank String title, @NotNull LocalDate startDate,
                                    @Min(1) @Max(30) int dayCount, @NotNull @Valid Money budget,
                                    @NotBlank String pace, @Min(1) @Max(20) int travelerCount,
                                    List<String> interestTags, String specialRequirements,
                                    @NotEmpty List<@Valid CityRequest> cities) {}
    public record UpdateTripRequest(String title, LocalDate startDate, @Min(1) @Max(30) Integer dayCount,
                                    @Valid Money budget, String pace, @Min(1) @Max(20) Integer travelerCount,
                                    List<String> interestTags, String specialRequirements, String status) {}
    public record TripResponse(UUID id, String city, String country, String title, LocalDate startDate,
                               int dayCount, Money budget, String pace, int travelerCount,
                               List<String> interestTags, String specialRequirements, String status,
                               String tone, long version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}
    public record CityResponse(UUID id, String cityName, String countryCode, LocalDate arrivalDate,
                               LocalDate departureDate, int sortOrder) {}
    public record PlaceRequest(@NotBlank String name, String englishName, @NotBlank String category,
                               String address, Double latitude, Double longitude,
                               String provider, String providerPlaceId) {
        public PlaceRequest(String name, String englishName, String category, String address,
                            Double latitude, Double longitude) {
            this(name, englishName, category, address, latitude, longitude, null, null);
        }
    }
    public record PlaceResponse(UUID id, String name, String englishName, String category, String address,
                                Double latitude, Double longitude, String provider, String providerPlaceId) {}
    public record CreateItemRequest(@NotNull @Valid PlaceRequest place, @NotNull LocalTime startTime,
                                    @Min(15) int durationMinutes, String priority,
                                    @NotNull @Valid Money estimatedCost, String note,
                                    String transportSuggestion, boolean locked, @Min(0) int sortOrder) {}
    public record UpdateItemRequest(LocalTime startTime, @Min(15) Integer durationMinutes, String priority,
                                    @Valid Money estimatedCost, String note, String transportSuggestion,
                                    Boolean locked, String status) {}
    public record ItemOrder(UUID itemId, @Min(0) int sortOrder) {}
    public record OrderItemsRequest(long version, @NotEmpty List<@Valid ItemOrder> items) {}
    public record MoveItemRequest(@NotNull UUID targetDayId, @Min(0) int sortOrder,
                                  LocalTime startTime) {}
    public record ItemResponse(UUID id, UUID dayId, String type, LocalTime startTime, int durationMinutes,
                               String priority, Money estimatedCost, String note, String transportSuggestion,
                               boolean locked, String status, int sortOrder, PlaceResponse place) {}
    public record DayResponse(UUID id, UUID tripCityId, int dayNumber, LocalDate date, String title,
                              LocalTime availableFrom, LocalTime availableUntil, UUID activeRoutePlanId,
                              List<ItemResponse> items, RoutePlanResponse activeRoutePlan) {}
    public record PlannerResponse(TripResponse trip, List<CityResponse> cities, List<DayResponse> days,
                                  long version) {}
    public record OverviewResponse(TripResponse trip, List<DayResponse> days, int placeCount,
                                   Money plannedCost) {}
    public record GenerateRouteRequest(List<String> travelModes, String optimizeFor,
                                       LocalTime departureTime, boolean returnToHotel,
                                       boolean preserveLockedItems) {}
    public record RouteLegResponse(UUID fromItemId, UUID toItemId, String mode,
                                   int durationMinutes, int distanceMeters, String polyline) {}
    public record RoutePlanResponse(UUID id, UUID dayId, int version, String status,
                                    int distanceMeters, int travelMinutes, int walkingMinutes,
                                    long estimatedTransportCost, List<UUID> orderedItemIds,
                                    List<RouteLegResponse> legs, List<String> warnings,
                                    String provider, OffsetDateTime calculatedAt,
                                    boolean activatable, String activationBlockReason) {}
}
