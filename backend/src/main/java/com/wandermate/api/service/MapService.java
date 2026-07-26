package com.wandermate.api.service;

import com.wandermate.api.config.MapProperties;
import com.wandermate.api.dto.MapDtos.*;
import com.wandermate.api.map.MapProvider;
import com.wandermate.api.support.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class MapService {
    private final MapProperties properties;
    private final MapProvider provider;

    public MapService(MapProperties properties, List<MapProvider> providers) {
        this.properties = properties;
        this.provider = providers.stream()
            .filter(item -> item.name().equalsIgnoreCase(properties.getProvider()))
            .findFirst().orElseGet(() -> providers.stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("No map provider registered")));
    }

    public MapConfigResponse config() {
        String jsKey = Optional.ofNullable(properties.getAmap().getJsKey()).orElse("");
        String securityCode = Optional.ofNullable(properties.getAmap().getSecurityCode()).orElse("");
        return new MapConfigResponse(provider.name(), !jsKey.isBlank() && !securityCode.isBlank(), provider.configured(),
            jsKey, securityCode, "GCJ02");
    }

    public List<MapPlaceResponse> search(String city, String keyword, String category) {
        if (keyword == null || keyword.trim().length() < 2) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "MAP_KEYWORD_TOO_SHORT", "地点关键词至少需要两个字符");
        }
        return provider.searchPlaces(city, keyword.trim(), category).stream()
            .map(place -> new MapPlaceResponse(place.provider(), place.providerPlaceId(), place.name(),
                place.address(), place.category(), place.latitude(), place.longitude())).toList();
    }

    public MapRouteResponse route(MapRouteRequest request) {
        var result = provider.route(new MapProvider.MapPoint(request.origin().latitude(), request.origin().longitude()),
            new MapProvider.MapPoint(request.destination().latitude(), request.destination().longitude()),
            request.mode(), request.city());
        return new MapRouteResponse(result.provider(), result.mode(), result.durationMinutes(),
            result.distanceMeters(), result.polyline(), List.of());
    }

    public Optional<MapProvider.MapRoute> tryRoute(Double fromLat, Double fromLng, Double toLat, Double toLng,
                                                    String mode, String city) {
        if (!provider.configured() || fromLat == null || fromLng == null || toLat == null || toLng == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(provider.route(new MapProvider.MapPoint(fromLat, fromLng),
                new MapProvider.MapPoint(toLat, toLng), mode, city));
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
    }
}
