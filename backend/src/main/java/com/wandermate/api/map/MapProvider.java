package com.wandermate.api.map;

import java.util.List;

public interface MapProvider {
    String name();
    boolean configured();
    List<MapPlace> searchPlaces(String city, String keyword, String category);
    MapRoute route(MapPoint origin, MapPoint destination, String mode, String city);

    record MapPoint(double latitude, double longitude) {}
    record MapPlace(String provider, String providerPlaceId, String name, String address,
                    String category, double latitude, double longitude) {}
    record MapRoute(String provider, String mode, int durationMinutes,
                    int distanceMeters, String polyline) {}
}
