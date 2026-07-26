package com.wandermate.api.controller;

import com.wandermate.api.dto.ApiEnvelope;
import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.service.TripService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController @RequestMapping("/api/v1/trips/{tripId}/days/{dayId}/items")
public class TripItemController {
    private final TripService service;
    public TripItemController(TripService service) { this.service = service; }
    @PostMapping public ResponseEntity<ApiEnvelope<ItemResponse>> add(@PathVariable UUID tripId, @PathVariable UUID dayId, @Valid @RequestBody CreateItemRequest request) { return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.of(service.addItem(tripId, dayId, request))); }
    @PatchMapping("/{itemId}") public ApiEnvelope<ItemResponse> update(@PathVariable UUID tripId, @PathVariable UUID dayId, @PathVariable UUID itemId, @Valid @RequestBody UpdateItemRequest request) { return ApiEnvelope.of(service.updateItem(tripId, dayId, itemId, request)); }
    @DeleteMapping("/{itemId}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable UUID tripId, @PathVariable UUID dayId, @PathVariable UUID itemId) { service.deleteItem(tripId, dayId, itemId); }
    @PutMapping("/order") public ApiEnvelope<List<ItemResponse>> reorder(@PathVariable UUID tripId, @PathVariable UUID dayId, @Valid @RequestBody OrderItemsRequest request) { return ApiEnvelope.of(service.reorder(tripId, dayId, request)); }
    @PostMapping("/{itemId}/move") public ApiEnvelope<ItemResponse> move(@PathVariable UUID tripId, @PathVariable UUID dayId, @PathVariable UUID itemId, @Valid @RequestBody MoveItemRequest request) { return ApiEnvelope.of(service.moveItem(tripId, dayId, itemId, request)); }
    @PostMapping("/{itemId}/complete") public ApiEnvelope<ItemResponse> complete(@PathVariable UUID tripId, @PathVariable UUID dayId, @PathVariable UUID itemId) { return ApiEnvelope.of(service.updateItem(tripId, dayId, itemId, new UpdateItemRequest(null, null, null, null, null, null, null, "COMPLETED"))); }
    @PostMapping("/{itemId}/skip") public ApiEnvelope<ItemResponse> skip(@PathVariable UUID tripId, @PathVariable UUID dayId, @PathVariable UUID itemId) { return ApiEnvelope.of(service.updateItem(tripId, dayId, itemId, new UpdateItemRequest(null, null, null, null, null, null, null, "SKIPPED"))); }
}
