package com.wandermate.api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public final class MapDtos {
    private MapDtos() {}

    public record MapConfigResponse(
        String provider,
        boolean displayEnabled,
        boolean searchEnabled,
        String jsKey,
        String securityCode,
        String coordinateSystem
    ) {}

    public record MapPlaceResponse(
        String provider,
        String providerPlaceId,
        String name,
        String address,
        String category,
        Double latitude,
        Double longitude
    ) {}

    public record MapPoint(@NotNull Double latitude, @NotNull Double longitude) {}

    public record MapRouteRequest(
        @NotNull @Valid MapPoint origin,
        @NotNull @Valid MapPoint destination,
        @NotBlank String mode,
        String city
    ) {}

    public record MapRouteResponse(
        String provider,
        String mode,
        int durationMinutes,
        int distanceMeters,
        String polyline,
        List<String> warnings
    ) {}
}
