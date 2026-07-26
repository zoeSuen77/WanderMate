package com.wandermate.api.controller;

import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.MapDtos.*;
import com.wandermate.api.service.MapService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/map")
public class MapController {
    private final MapService service;
    public MapController(MapService service) { this.service = service; }

    @GetMapping("/config")
    public ApiEnvelope<MapConfigResponse> config() { return ApiEnvelope.of(service.config()); }

    @GetMapping("/places/search")
    public ApiEnvelope<List<MapPlaceResponse>> search(@RequestParam String city,
                                                       @RequestParam String keyword,
                                                       @RequestParam(required = false) String category) {
        return ApiEnvelope.of(service.search(city, keyword, category));
    }

    @PostMapping("/routes")
    public ApiEnvelope<MapRouteResponse> route(@Valid @RequestBody MapRouteRequest request) {
        return ApiEnvelope.of(service.route(request));
    }
}
