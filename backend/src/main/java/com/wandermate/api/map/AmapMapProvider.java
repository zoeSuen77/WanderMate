package com.wandermate.api.map;

import tools.jackson.databind.JsonNode;
import com.wandermate.api.config.MapProperties;
import com.wandermate.api.support.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class AmapMapProvider implements MapProvider {
    private final MapProperties properties;
    private final RestClient client;

    public AmapMapProvider(MapProperties properties) {
        this.properties = properties;
        this.client = RestClient.builder().baseUrl("https://restapi.amap.com").build();
    }

    @Override public String name() { return "AMAP"; }
    @Override public boolean configured() {
        return properties.getAmap().getWebServiceKey() != null
            && !properties.getAmap().getWebServiceKey().isBlank();
    }

    @Override
    public List<MapPlace> searchPlaces(String city, String keyword, String category) {
        requireConfigured();
        JsonNode root = client.get().uri(builder -> builder
            .path("/v3/place/text")
            .queryParam("key", properties.getAmap().getWebServiceKey())
            .queryParam("keywords", keyword)
            .queryParam("city", city)
            .queryParam("citylimit", true)
            .queryParam("offset", 15)
            .queryParam("page", 1)
            .queryParam("extensions", "all")
            .build()).retrieve().body(JsonNode.class);
        ensureSuccess(root);
        List<MapPlace> result = new ArrayList<>();
        if (root == null) return result;
        for (JsonNode poi : root.path("pois")) {
            String[] coordinate = poi.path("location").asText("").split(",");
            if (coordinate.length != 2) continue;
            String mappedCategory = category == null || category.isBlank()
                ? mapCategory(poi.path("typecode").asText(), poi.path("type").asText())
                : normalizeCategory(category);
            result.add(new MapPlace(name(), poi.path("id").asText(), poi.path("name").asText(),
                poi.path("address").isArray() ? "" : poi.path("address").asText(""),
                mappedCategory, Double.parseDouble(coordinate[1]), Double.parseDouble(coordinate[0])));
        }
        return result;
    }

    @Override
    public MapRoute route(MapPoint origin, MapPoint destination, String mode, String city) {
        requireConfigured();
        String normalizedMode = normalizeMode(mode);
        String endpoint = switch (normalizedMode) {
            case "DRIVING" -> "/v5/direction/driving";
            case "BICYCLING" -> "/v5/direction/bicycling";
            case "TRANSIT" -> "/v5/direction/transit/integrated";
            default -> "/v5/direction/walking";
        };
        JsonNode root = client.get().uri(builder -> {
            var uri = builder.path(endpoint)
                .queryParam("key", properties.getAmap().getWebServiceKey())
                .queryParam("origin", coordinate(origin))
                .queryParam("destination", coordinate(destination))
                .queryParam("show_fields", "cost,polyline")
                .queryParam("alternative_route", 1);
            if ("TRANSIT".equals(normalizedMode)) {
                uri.queryParam("city1", city).queryParam("city2", city);
            }
            return uri.build();
        }).retrieve().body(JsonNode.class);
        ensureSuccess(root);
        JsonNode route = root == null ? null : root.path("route");
        JsonNode options = route == null ? null
            : (route.path("paths").isArray() ? route.path("paths") : route.path("transits"));
        if (options == null || options.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "MAP_ROUTE_EMPTY", "地图服务没有返回可用路线");
        }
        JsonNode first = options.get(0);
        int distance = number(first, "distance", 0);
        int durationSeconds = number(first.path("cost"), "duration", number(first, "duration", 0));
        List<String> polylines = new ArrayList<>();
        collectPolylines(first, polylines);
        return new MapRoute(name(), normalizedMode, Math.max(1, (int) Math.ceil(durationSeconds / 60.0)),
            distance, String.join(";", polylines));
    }

    private void collectPolylines(JsonNode node, List<String> output) {
        if (node == null || node.isMissingNode()) return;
        if (node.isObject()) {
            node.properties().forEach(entry -> {
                if ("polyline".equals(entry.getKey()) && entry.getValue().isTextual()
                    && !entry.getValue().asText().isBlank()) output.add(entry.getValue().asText());
                else collectPolylines(entry.getValue(), output);
            });
        } else if (node.isArray()) {
            node.forEach(child -> collectPolylines(child, output));
        }
    }

    private int number(JsonNode node, String field, int fallback) {
        if (node == null || node.isMissingNode()) return fallback;
        String value = node.path(field).asText("");
        try { return value.isBlank() ? fallback : (int) Math.round(Double.parseDouble(value)); }
        catch (NumberFormatException ignored) { return fallback; }
    }

    private void ensureSuccess(JsonNode root) {
        if (root == null || !"1".equals(root.path("status").asText())) {
            String message = root == null ? "地图服务无响应" : root.path("info").asText("地图服务调用失败");
            throw new ApiException(HttpStatus.BAD_GATEWAY, "MAP_PROVIDER_ERROR", message);
        }
    }

    private void requireConfigured() {
        if (!configured()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
            "MAP_PROVIDER_NOT_CONFIGURED", "尚未配置高德 Web 服务 Key");
    }

    private String coordinate(MapPoint point) { return point.longitude() + "," + point.latitude(); }
    private String normalizeMode(String mode) {
        String value = mode == null ? "WALKING" : mode.toUpperCase(Locale.ROOT);
        return switch (value) {
            case "DRIVING", "TRANSIT", "BICYCLING" -> value;
            default -> "WALKING";
        };
    }
    private String normalizeCategory(String category) {
        String value = category.toUpperCase(Locale.ROOT);
        return switch (value) {
            case "FOOD", "HOTEL", "SHOPPING" -> value;
            default -> "ATTRACTION";
        };
    }
    private String mapCategory(String typeCode, String type) {
        if (typeCode.startsWith("05") || type.contains("餐饮")) return "FOOD";
        if (typeCode.startsWith("10") || type.contains("住宿")) return "HOTEL";
        if (typeCode.startsWith("06") || type.contains("购物")) return "SHOPPING";
        return "ATTRACTION";
    }
}
