package com.wandermate.api.controller;
import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.service.TripService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController @RequestMapping("/api/v1/trips/{tripId}/days/{dayId}/route-plans")
public class RoutePlanController {
    private final TripService service;
    public RoutePlanController(TripService service) { this.service = service; }
    @PostMapping("/generate") public ApiEnvelope<RoutePlanResponse> generate(@PathVariable UUID tripId, @PathVariable UUID dayId, @Valid @RequestBody GenerateRouteRequest request) { return ApiEnvelope.of(service.generateRoute(tripId, dayId, request)); }
    @GetMapping public ApiEnvelope<List<RoutePlanResponse>> history(@PathVariable UUID tripId, @PathVariable UUID dayId) { return ApiEnvelope.of(service.routeHistory(tripId, dayId)); }
    @PostMapping("/{routePlanId}/activate") public ApiEnvelope<RoutePlanResponse> activate(@PathVariable UUID tripId, @PathVariable UUID dayId, @PathVariable UUID routePlanId) { return ApiEnvelope.of(service.activateRoute(tripId, dayId, routePlanId)); }
}
