package com.wandermate.api.controller;

import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.service.TripService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController @RequestMapping("/api/v1/trips")
public class TripController {
    private final TripService service;
    public TripController(TripService service) { this.service = service; }

    @GetMapping public ApiEnvelope<List<TripResponse>> list(@RequestParam(required = false) String status, @RequestParam(required = false) String query) { return ApiEnvelope.of(service.list(status, query)); }
    @PostMapping public ResponseEntity<ApiEnvelope<TripResponse>> create(@Valid @RequestBody CreateTripRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.of(service.create(request))); }
    @GetMapping("/{tripId}") public ApiEnvelope<TripResponse> get(@PathVariable UUID tripId) { return ApiEnvelope.of(service.get(tripId)); }
    @PatchMapping("/{tripId}") public ApiEnvelope<TripResponse> update(@PathVariable UUID tripId, @Valid @RequestBody UpdateTripRequest request) { return ApiEnvelope.of(service.update(tripId, request)); }
    @DeleteMapping("/{tripId}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable UUID tripId) { service.delete(tripId); }
    @GetMapping("/{tripId}/overview") public ApiEnvelope<OverviewResponse> overview(@PathVariable UUID tripId) { return ApiEnvelope.of(service.overview(tripId)); }
    @GetMapping("/{tripId}/planner") public ApiEnvelope<PlannerResponse> planner(@PathVariable UUID tripId) { return ApiEnvelope.of(service.planner(tripId)); }
    @GetMapping("/{tripId}/days") public ApiEnvelope<List<DayResponse>> days(@PathVariable UUID tripId) { return ApiEnvelope.of(service.getDays(tripId)); }
}
