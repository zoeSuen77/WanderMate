package com.wandermate.api.controller;
import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.TripDtos.PlaceResponse;
import com.wandermate.api.service.TripService;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/api/v1/places")
public class PlaceController {
    private final TripService service;
    public PlaceController(TripService service) { this.service = service; }
    @GetMapping("/search") public ApiEnvelope<List<PlaceResponse>> search(@RequestParam(defaultValue = "") String query) { return ApiEnvelope.of(service.searchPlaces(query)); }
}
