package com.wandermate.api.service;

import com.wandermate.api.domain.*;
import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.repository.*;
import com.wandermate.api.support.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class TripService {
    public static final UUID LOCAL_USER_ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private final TripRepository trips; private final TripCityRepository cities; private final TripDayRepository days;
    private final PlaceRepository places; private final TripItemRepository items; private final RoutePlanRepository routePlans;
    private final RouteLegRepository routeLegs; private final MapService mapService;

    public TripService(TripRepository trips, TripCityRepository cities, TripDayRepository days,
                       PlaceRepository places, TripItemRepository items, RoutePlanRepository routePlans,
                       RouteLegRepository routeLegs, MapService mapService) {
        this.trips = trips; this.cities = cities; this.days = days; this.places = places; this.items = items;
        this.routePlans = routePlans; this.routeLegs = routeLegs; this.mapService = mapService;
    }

    @Transactional(readOnly = true)
    public List<TripResponse> list(String status, String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return trips.findByUserIdAndDeletedFalseOrderByStartDateAsc(LOCAL_USER_ID).stream()
            .filter(t -> status == null || status.isBlank() || t.status.equalsIgnoreCase(status))
            .filter(t -> needle.isBlank() || (t.title + t.city).toLowerCase(Locale.ROOT).contains(needle))
            .map(this::tripResponse).toList();
    }

    @Transactional
    public TripResponse create(CreateTripRequest request) {
        TripEntity trip = new TripEntity(LOCAL_USER_ID);
        trip.title = request.title().trim(); trip.startDate = request.startDate(); trip.dayCount = request.dayCount();
        trip.budgetAmount = request.budget().amount(); trip.currency = request.budget().currency();
        trip.pace = normalizePace(request.pace()); trip.travelerCount = request.travelerCount();
        trip.interestTags = String.join(",", Optional.ofNullable(request.interestTags()).orElse(List.of()));
        trip.specialRequirements = Optional.ofNullable(request.specialRequirements()).orElse("");
        CityRequest primary = request.cities().stream().min(Comparator.comparingInt(CityRequest::sortOrder)).orElseThrow();
        trip.city = primary.cityName(); trip.country = countryName(primary.countryCode()); trip.tone = tone(primary.cityName());
        trips.save(trip);

        List<TripCityEntity> cityEntities = new ArrayList<>();
        for (CityRequest input : request.cities()) {
            TripCityEntity city = new TripCityEntity(); city.id = UUID.randomUUID(); city.tripId = trip.id;
            city.cityName = input.cityName(); city.countryCode = input.countryCode(); city.arrivalDate = input.arrivalDate();
            city.departureDate = input.departureDate(); city.sortOrder = input.sortOrder(); cityEntities.add(cities.save(city));
        }
        createDays(trip, cityEntities.get(0).id, 1, trip.dayCount);
        return tripResponse(trip);
    }

    @Transactional(readOnly = true) public TripResponse get(UUID tripId) { return tripResponse(requireTrip(tripId)); }

    @Transactional
    public TripResponse update(UUID tripId, UpdateTripRequest request) {
        TripEntity trip = requireTrip(tripId); int oldDays = trip.dayCount;
        if (request.title() != null && !request.title().isBlank()) trip.title = request.title().trim();
        if (request.startDate() != null) trip.startDate = request.startDate();
        if (request.dayCount() != null) trip.dayCount = request.dayCount();
        if (request.budget() != null) { trip.budgetAmount = request.budget().amount(); trip.currency = request.budget().currency(); }
        if (request.pace() != null) trip.pace = normalizePace(request.pace());
        if (request.travelerCount() != null) trip.travelerCount = request.travelerCount();
        if (request.interestTags() != null) trip.interestTags = String.join(",", request.interestTags());
        if (request.specialRequirements() != null) trip.specialRequirements = request.specialRequirements();
        if (request.status() != null) trip.status = normalizeStatus(request.status());
        List<TripDayEntity> current = days.findByTripIdOrderByDayNumber(tripId);
        if (trip.dayCount > oldDays) createDays(trip, current.isEmpty() ? null : current.get(0).tripCityId, oldDays + 1, trip.dayCount);
        if (trip.dayCount < oldDays) current.stream().filter(day -> day.dayNumber > trip.dayCount).forEach(this::deleteDayData);
        current = days.findByTripIdOrderByDayNumber(tripId);
        current.forEach(day -> { day.date = trip.startDate.plusDays(day.dayNumber - 1L); days.save(day); });
        return tripResponse(trips.save(trip));
    }

    @Transactional public void delete(UUID tripId) { TripEntity trip = requireTrip(tripId); trip.deleted = true; trips.save(trip); }

    @Transactional(readOnly = true)
    public PlannerResponse planner(UUID tripId) {
        TripEntity trip = requireTrip(tripId);
        return new PlannerResponse(tripResponse(trip), cities.findByTripIdOrderBySortOrder(tripId).stream().map(this::cityResponse).toList(),
            dayResponses(tripId), trip.version);
    }

    @Transactional(readOnly = true)
    public OverviewResponse overview(UUID tripId) {
        TripEntity trip = requireTrip(tripId); List<DayResponse> dayList = dayResponses(tripId);
        List<ItemResponse> all = dayList.stream().flatMap(day -> day.items().stream()).toList();
        long cost = all.stream().mapToLong(item -> item.estimatedCost().amount()).sum();
        return new OverviewResponse(tripResponse(trip), dayList, all.size(), new Money(cost, trip.currency));
    }

    @Transactional(readOnly = true)
    public List<DayResponse> getDays(UUID tripId) { requireTrip(tripId); return dayResponses(tripId); }

    @Transactional
    public ItemResponse addItem(UUID tripId, UUID dayId, CreateItemRequest request) {
        TripEntity trip = requireTrip(tripId); TripDayEntity day = requireDay(tripId, dayId);
        assertNotDuplicatePlace(tripId, request.place());
        PlaceEntity place = new PlaceEntity(); place.id = UUID.randomUUID(); place.userId = LOCAL_USER_ID;
        place.name = request.place().name().trim(); place.englishName = request.place().englishName();
        place.category = normalizeCategory(request.place().category()); place.address = request.place().address();
        place.latitude = request.place().latitude(); place.longitude = request.place().longitude();
        place.provider = Optional.ofNullable(request.place().provider()).filter(value -> !value.isBlank()).orElse("USER");
        place.providerPlaceId = request.place().providerPlaceId();
        place.createdAt = OffsetDateTime.now(); places.save(place);

        TripItemEntity item = new TripItemEntity(); item.id = UUID.randomUUID(); item.tripDayId = day.id; item.placeId = place.id;
        item.type = "PLACE"; item.startTime = request.startTime(); item.durationMinutes = request.durationMinutes();
        item.priority = Optional.ofNullable(request.priority()).orElse("WANT_TO_GO");
        item.estimatedCost = request.estimatedCost().amount(); item.currency = request.estimatedCost().currency();
        item.note = Optional.ofNullable(request.note()).orElse(""); item.transportSuggestion = Optional.ofNullable(request.transportSuggestion()).orElse("待规划");
        item.locked = request.locked(); item.status = "PENDING";
        int next = items.findByTripDayIdOrderBySortOrder(day.id).stream().mapToInt(i -> i.sortOrder).max().orElse(-1) + 1;
        item.sortOrder = Math.max(request.sortOrder(), next); items.save(item);
        invalidateRoute(day); touchTrip(trip);
        return itemResponse(item, place);
    }

    @Transactional
    public ItemResponse updateItem(UUID tripId, UUID dayId, UUID itemId, UpdateItemRequest request) {
        TripEntity trip = requireTrip(tripId); TripDayEntity day = requireDay(tripId, dayId); TripItemEntity item = requireItem(dayId, itemId);
        boolean affectsRoute = request.startTime() != null || request.durationMinutes() != null || request.priority() != null
            || request.locked() != null || "SKIPPED".equalsIgnoreCase(request.status());
        if (request.startTime() != null) item.startTime = request.startTime();
        if (request.durationMinutes() != null) item.durationMinutes = request.durationMinutes();
        if (request.priority() != null) item.priority = request.priority();
        if (request.estimatedCost() != null) { item.estimatedCost = request.estimatedCost().amount(); item.currency = request.estimatedCost().currency(); }
        if (request.note() != null) item.note = request.note();
        if (request.transportSuggestion() != null) item.transportSuggestion = request.transportSuggestion();
        if (request.locked() != null) item.locked = request.locked();
        if (request.status() != null) item.status = normalizeItemStatus(request.status());
        items.save(item); if (affectsRoute) invalidateRoute(day); touchTrip(trip);
        return itemResponse(item, places.findById(item.placeId).orElse(null));
    }

    @Transactional public void deleteItem(UUID tripId, UUID dayId, UUID itemId) {
        TripEntity trip = requireTrip(tripId); TripDayEntity day = requireDay(tripId, dayId);
        TripItemEntity item = requireItem(dayId, itemId); items.delete(item); items.flush();
        normalizeDayOrder(dayId); invalidateRoute(day); touchTrip(trip);
    }

    @Transactional
    public List<ItemResponse> reorder(UUID tripId, UUID dayId, OrderItemsRequest request) {
        TripEntity trip = requireTrip(tripId); requireDay(tripId, dayId);
        if (request.version() != trip.version) throw new ApiException(HttpStatus.CONFLICT, "TRIP_VERSION_CONFLICT", "行程已在其他位置被修改");
        Map<UUID, Integer> order = request.items().stream().collect(Collectors.toMap(ItemOrder::itemId, ItemOrder::sortOrder));
        List<TripItemEntity> list = items.findByTripDayIdOrderBySortOrder(dayId);
        list.forEach(item -> item.sortOrder += 1000); items.saveAllAndFlush(list);
        list.forEach(item -> { if (order.containsKey(item.id)) item.sortOrder = order.get(item.id); }); items.saveAll(list);
        invalidateRoute(requireDay(tripId, dayId)); touchTrip(trip);
        return list.stream().sorted(Comparator.comparingInt(i -> i.sortOrder)).map(i -> itemResponse(i, places.findById(i.placeId).orElse(null))).toList();
    }

    @Transactional
    public ItemResponse moveItem(UUID tripId, UUID sourceDayId, UUID itemId, MoveItemRequest request) {
        TripEntity trip = requireTrip(tripId); TripDayEntity source = requireDay(tripId, sourceDayId);
        TripDayEntity target = requireDay(tripId, request.targetDayId()); TripItemEntity item = requireItem(sourceDayId, itemId);
        if (source.id.equals(target.id)) {
            List<TripItemEntity> reordered = items.findByTripDayIdOrderBySortOrder(source.id);
            reordered.remove(item); reordered.add(Math.min(request.sortOrder(), reordered.size()), item);
            saveOrder(reordered); if (request.startTime() != null) item.startTime = request.startTime(); items.save(item);
        } else {
            List<TripItemEntity> sourceItems = items.findByTripDayIdOrderBySortOrder(source.id);
            List<TripItemEntity> targetItems = items.findByTripDayIdOrderBySortOrder(target.id);
            sourceItems.forEach(value -> value.sortOrder += 1000);
            targetItems.forEach(value -> value.sortOrder += 1000);
            items.saveAllAndFlush(sourceItems); items.saveAllAndFlush(targetItems);
            sourceItems.remove(item); targetItems.removeIf(value -> value.id.equals(item.id));
            item.tripDayId = target.id; item.sortOrder = 100_000;
            if (request.startTime() != null) item.startTime = request.startTime();
            items.saveAndFlush(item);
            targetItems.add(Math.min(request.sortOrder(), targetItems.size()), item);
            saveOrder(sourceItems); saveOrder(targetItems);
        }
        invalidateRoute(source); if (!source.id.equals(target.id)) invalidateRoute(target); touchTrip(trip);
        return itemResponse(item, places.findById(item.placeId).orElse(null));
    }

    @Transactional(readOnly = true)
    public ItemResponse item(UUID tripId, UUID dayId, UUID itemId) {
        requireTrip(tripId); requireDay(tripId, dayId);
        TripItemEntity item = requireItem(dayId, itemId);
        return itemResponse(item, places.findById(item.placeId).orElse(null));
    }

    @Transactional(readOnly = true)
    public List<PlaceResponse> searchPlaces(String query) {
        return places.findTop20ByUserIdAndNameContainingIgnoreCaseOrderByName(LOCAL_USER_ID, Optional.ofNullable(query).orElse(""))
            .stream().map(this::placeResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<RoutePlanResponse> routeHistory(UUID tripId, UUID dayId) {
        requireTrip(tripId); requireDay(tripId, dayId);
        return routePlans.findByTripDayIdOrderByPlanVersionDesc(dayId).stream()
            .map(plan -> routePlanResponse(plan, dayId)).toList();
    }


    @Transactional
    public RoutePlanResponse activateRoute(UUID tripId, UUID dayId, UUID routePlanId) {
        TripEntity trip = requireTrip(tripId);
        TripDayEntity day = requireDay(tripId, dayId);
        RoutePlanEntity plan = routePlans.findById(routePlanId)
            .filter(value -> value.tripDayId.equals(dayId))
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ROUTE_PLAN_NOT_FOUND", "路线历史版本不存在"));
        if (routePlanId.equals(day.activeRoutePlanId) && "ACTIVE".equals(plan.status)) {
            return routePlanResponse(plan, dayId);
        }
        String blockReason = activationBlockReason(plan, day);
        if (blockReason != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ROUTE_PLAN_INCOMPATIBLE", blockReason);
        }

        List<TripItemEntity> currentItems = items.findByTripDayIdOrderBySortOrder(dayId);
        Map<UUID, TripItemEntity> byId = currentItems.stream()
            .collect(Collectors.toMap(item -> item.id, item -> item));
        List<UUID> storedOrder = parseIds(plan.orderedItemIds);
        if (storedOrder.size() != currentItems.size() || !byId.keySet().equals(new HashSet<>(storedOrder))) {
            throw new ApiException(HttpStatus.CONFLICT, "ROUTE_PLAN_INCOMPATIBLE", "当前地点集合已变化，请重新生成路线");
        }
        saveOrder(storedOrder.stream().map(byId::get).toList());

        routePlans.findByTripDayIdOrderByPlanVersionDesc(dayId).forEach(candidate -> {
            candidate.status = candidate.id.equals(plan.id) ? "ACTIVE" : "SUPERSEDED";
            routePlans.save(candidate);
        });
        day.activeRoutePlanId = plan.id;
        days.save(day);
        touchTrip(trip);
        return routePlanResponse(plan, dayId);
    }

    @Transactional
    public RoutePlanResponse generateRoute(UUID tripId, UUID dayId, GenerateRouteRequest request) {
        TripEntity trip = requireTrip(tripId); TripDayEntity day = requireDay(tripId, dayId);
        List<TripItemEntity> list = items.findByTripDayIdOrderBySortOrder(dayId);
        if (list.isEmpty()) throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "ROUTE_EMPTY", "当天没有可规划的地点");
        list = optimizeSpatialOrder(list, request.preserveLockedItems());
        list.forEach(item -> item.sortOrder += 1000);
        items.saveAllAndFlush(list);
        for (int i = 0; i < list.size(); i++) {
            list.get(i).sortOrder = i;
        }
        int nextVersion = routePlans.findByTripDayIdOrderByPlanVersionDesc(dayId).stream().mapToInt(p -> p.planVersion).max().orElse(0) + 1;
        RoutePlanEntity plan = new RoutePlanEntity(); plan.id = UUID.randomUUID(); plan.tripDayId = dayId; plan.planVersion = nextVersion;
        plan.status = "ACTIVE";
        plan.createdAt = OffsetDateTime.now(); routePlans.save(plan);
        routePlans.findByTripDayIdOrderByPlanVersionDesc(dayId).stream().filter(p -> !p.id.equals(plan.id)).forEach(p -> { p.status = "SUPERSEDED"; routePlans.save(p); });
        List<RouteLegResponse> legs = new ArrayList<>();
        String preferredMode = Optional.ofNullable(request.travelModes()).orElse(List.of("WALKING")).stream()
            .findFirst().orElse("WALKING").toUpperCase(Locale.ROOT);
        boolean usedRealMap = false;
        boolean usedEstimate = false;
        for (int i = 0; i + 1 < list.size(); i++) {
            TripItemEntity from = list.get(i), to = list.get(i + 1); RouteLegEntity leg = new RouteLegEntity(); leg.id = UUID.randomUUID();
            PlaceEntity fromPlace = places.findById(from.placeId).orElse(null);
            PlaceEntity toPlace = places.findById(to.placeId).orElse(null);
            var realRoute = mapService.tryRoute(
                fromPlace == null ? null : fromPlace.latitude, fromPlace == null ? null : fromPlace.longitude,
                toPlace == null ? null : toPlace.latitude, toPlace == null ? null : toPlace.longitude,
                preferredMode, trip.city);
            leg.routePlanId = plan.id; leg.fromItemId = from.id; leg.toItemId = to.id; leg.sortOrder = i;
            if (realRoute.isPresent()) {
                var value = realRoute.get();
                leg.mode = value.mode(); leg.durationMinutes = value.durationMinutes();
                leg.distanceMeters = value.distanceMeters(); leg.polyline = value.polyline();
                usedRealMap = true;
            } else {
                leg.mode = i % 2 == 0 ? "WALKING" : "TRANSIT";
                leg.durationMinutes = leg.mode.equals("WALKING") ? 12 : 20;
                leg.distanceMeters = leg.mode.equals("WALKING") ? 900 : 3200;
                usedEstimate = true;
            }
            to.transportSuggestion = transportText(leg.mode, leg.durationMinutes);
            routeLegs.save(leg);
            plan.distanceMeters += leg.distanceMeters;
            plan.travelMinutes += leg.durationMinutes;
            if ("WALKING".equals(leg.mode)) plan.walkingMinutes += leg.durationMinutes;
            if ("TRANSIT".equals(leg.mode)) plan.estimatedTransportCost += 300;
            legs.add(new RouteLegResponse(from.id, to.id, leg.mode, leg.durationMinutes, leg.distanceMeters, leg.polyline));
        }
        LocalTime cursor = Optional.ofNullable(request.departureTime()).orElse(day.availableFrom);
        boolean scheduleConflict = false;
        for (int i = 0; i < list.size(); i++) {
            TripItemEntity item = list.get(i);
            if (request.preserveLockedItems() && item.locked) {
                if (item.startTime.isBefore(cursor)) scheduleConflict = true;
            } else {
                item.startTime = cursor;
            }
            int travel = i < legs.size() ? legs.get(i).durationMinutes() : 0;
            cursor = item.startTime.plusMinutes(item.durationMinutes + travel);
        }
        plan.provider = usedRealMap ? (usedEstimate ? "MIXED" : "AMAP") : "ESTIMATE";
        items.saveAllAndFlush(list);
        plan.inputSignature = routeInputSignature(dayId);
        routePlans.save(plan);
        day.activeRoutePlanId = plan.id; days.save(day); touchTrip(trip);
        List<String> warnings = new ArrayList<>();
        if (list.size() > 1 && !usedRealMap) warnings.add("未配置地图 Key 或地点缺少坐标，当前使用本地确定性估算");
        else if (usedEstimate) warnings.add("部分地点缺少坐标，相关路段使用本地估算");
        if (scheduleConflict) warnings.add("锁定地点的时间与前序行程冲突，请手动调整");
        if (cursor.isAfter(day.availableUntil)) warnings.add("行程预计超过当天可用时间");
        plan.orderedItemIds = list.stream().map(item -> item.id.toString()).collect(Collectors.joining(","));
        plan.warnings = String.join("\n", warnings); routePlans.save(plan);
        return routePlanResponse(plan, dayId);
    }

    private void createDays(TripEntity trip, UUID cityId, int from, int to) {
        for (int n = from; n <= to; n++) { TripDayEntity day = new TripDayEntity(); day.id = UUID.randomUUID(); day.tripId = trip.id; day.tripCityId = cityId;
            day.dayNumber = n; day.date = trip.startDate.plusDays(n - 1L); day.title = n == 1 ? "初见" + trip.city : trip.city + "漫游";
            day.availableFrom = LocalTime.of(9, 0); day.availableUntil = LocalTime.of(21, 0); days.save(day); }
    }
    private void deleteDayData(TripDayEntity day) {
        items.deleteByTripDayId(day.id);
        List<RoutePlanEntity> plans = routePlans.findByTripDayIdOrderByPlanVersionDesc(day.id);
        plans.forEach(plan -> routeLegs.deleteByRoutePlanId(plan.id));
        routePlans.deleteAll(plans);
        days.delete(day);
    }
    private TripEntity requireTrip(UUID id) { TripEntity trip = trips.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "TRIP_NOT_FOUND", "旅行计划不存在")); if (trip.deleted || !trip.userId.equals(LOCAL_USER_ID)) throw new ApiException(HttpStatus.NOT_FOUND, "TRIP_NOT_FOUND", "旅行计划不存在"); return trip; }
    private TripDayEntity requireDay(UUID tripId, UUID dayId) { return days.findByIdAndTripId(dayId, tripId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "DAY_NOT_FOUND", "每日行程不存在")); }
    private TripItemEntity requireItem(UUID dayId, UUID itemId) { return items.findByIdAndTripDayId(itemId, dayId).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "ITEM_NOT_FOUND", "行程项目不存在")); }
    private List<DayResponse> dayResponses(UUID tripId) { return days.findByTripIdOrderByDayNumber(tripId).stream().map(day -> new DayResponse(day.id, day.tripCityId, day.dayNumber, day.date, day.title, day.availableFrom, day.availableUntil, day.activeRoutePlanId, items.findByTripDayIdOrderBySortOrder(day.id).stream().map(item -> itemResponse(item, places.findById(item.placeId).orElse(null))).toList(), activeRoutePlan(day))).toList(); }
    private RoutePlanResponse activeRoutePlan(TripDayEntity day) {
        if (day.activeRoutePlanId == null) return null;
        return routePlans.findById(day.activeRoutePlanId).map(plan -> routePlanResponse(plan, day.id)).orElse(null);
    }

    private RoutePlanResponse routePlanResponse(RoutePlanEntity plan, UUID dayId) {
        List<RouteLegResponse> legs = routeLegs.findByRoutePlanIdOrderBySortOrder(plan.id).stream()
            .map(leg -> new RouteLegResponse(leg.fromItemId, leg.toItemId, leg.mode, leg.durationMinutes, leg.distanceMeters, leg.polyline)).toList();
        List<UUID> order = parseIds(plan.orderedItemIds);
        if (order.isEmpty()) order = items.findByTripDayIdOrderBySortOrder(dayId).stream().map(item -> item.id).toList();
        List<String> warnings = Optional.ofNullable(plan.warnings).filter(value -> !value.isBlank())
            .map(value -> Arrays.asList(value.split("\\n"))).orElse(List.of());
        TripDayEntity day = days.findById(dayId).orElse(null);
        String blockReason = day == null ? "每日行程不存在" : activationBlockReason(plan, day);
        return new RoutePlanResponse(plan.id, dayId, plan.planVersion, plan.status, plan.distanceMeters,
            plan.travelMinutes, plan.walkingMinutes, plan.estimatedTransportCost, order, legs, warnings,
            Optional.ofNullable(plan.provider).orElse("ESTIMATE"), plan.createdAt,
            blockReason == null, blockReason);
    }


    private String activationBlockReason(RoutePlanEntity plan, TripDayEntity day) {
        if (plan.id.equals(day.activeRoutePlanId) && "ACTIVE".equals(plan.status)) return "当前正在使用";
        if ("FAILED".equals(plan.status) || "DRAFT".equals(plan.status)) return "该路线尚未成功生成";
        if (plan.inputSignature == null || plan.inputSignature.isBlank()) return "旧版本缺少兼容信息，请重新生成路线";
        if (!plan.inputSignature.equals(routeInputSignature(day.id))) return "当前地点、时间或约束已变化，请重新生成路线";
        return null;
    }

    private String routeInputSignature(UUID dayId) {
        String payload = items.findByTripDayIdOrderBySortOrder(dayId).stream()
            .sorted(Comparator.comparing(item -> item.id))
            .map(item -> {
                PlaceEntity place = places.findById(item.placeId).orElse(null);
                return String.join("~",
                    item.id.toString(),
                    Objects.toString(item.placeId, ""),
                    Objects.toString(item.startTime, ""),
                    Integer.toString(item.durationMinutes),
                    Objects.toString(item.priority, ""),
                    Boolean.toString(item.locked),
                    Objects.toString(item.status, ""),
                    place == null ? "" : Objects.toString(place.latitude, ""),
                    place == null ? "" : Objects.toString(place.longitude, ""));
            })
            .collect(Collectors.joining("|"));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    private List<UUID> parseIds(String value) {
        if (value == null || value.isBlank()) return List.of();
        try { return Arrays.stream(value.split(",")).map(UUID::fromString).toList(); }
        catch (IllegalArgumentException ignored) { return List.of(); }
    }

    private void assertNotDuplicatePlace(UUID tripId, PlaceRequest request) {
        if (request.providerPlaceId() == null || request.providerPlaceId().isBlank()) return;
        boolean duplicate = days.findByTripIdOrderByDayNumber(tripId).stream()
            .flatMap(day -> items.findByTripDayIdOrderBySortOrder(day.id).stream())
            .map(item -> places.findById(item.placeId).orElse(null)).filter(Objects::nonNull)
            .anyMatch(place -> request.providerPlaceId().equals(place.providerPlaceId)
                && Optional.ofNullable(request.provider()).orElse("USER").equalsIgnoreCase(place.provider));
        if (duplicate) throw new ApiException(HttpStatus.CONFLICT, "PLACE_ALREADY_IN_TRIP", "这个地点已经在当前旅行中");
    }

    private List<TripItemEntity> optimizeSpatialOrder(List<TripItemEntity> original, boolean preserveLocked) {
        List<TripItemEntity> list = new ArrayList<>(original);
        if (list.size() < 3 || (preserveLocked && list.stream().anyMatch(item -> item.locked))) return list;
        Map<UUID, PlaceEntity> byId = places.findAllById(list.stream().map(item -> item.placeId).toList())
            .stream().collect(Collectors.toMap(place -> place.id, place -> place));
        TripItemEntity first = list.stream().min(Comparator.comparing(item -> item.startTime)).orElse(list.get(0));
        List<TripItemEntity> remaining = new ArrayList<>(list); remaining.remove(first);
        List<TripItemEntity> result = new ArrayList<>(); result.add(first);
        while (!remaining.isEmpty()) {
            TripItemEntity current = result.get(result.size() - 1);
            TripItemEntity next = remaining.stream().min(Comparator
                .comparingDouble((TripItemEntity candidate) -> geoDistance(byId.get(current.placeId), byId.get(candidate.placeId)))
                .thenComparingInt(candidate -> candidate.sortOrder)).orElseThrow();
            result.add(next); remaining.remove(next);
        }
        return result;
    }

    private double geoDistance(PlaceEntity from, PlaceEntity to) {
        if (from == null || to == null || from.latitude == null || from.longitude == null
            || to.latitude == null || to.longitude == null) return Double.MAX_VALUE;
        double lat1 = Math.toRadians(from.latitude), lat2 = Math.toRadians(to.latitude);
        double dLat = lat2 - lat1, dLng = Math.toRadians(to.longitude - from.longitude);
        double value = Math.sin(dLat / 2) * Math.sin(dLat / 2)
            + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6_371_000 * 2 * Math.atan2(Math.sqrt(value), Math.sqrt(1 - value));
    }

    private void invalidateRoute(TripDayEntity day) {
        if (day.activeRoutePlanId == null) return;
        routePlans.findById(day.activeRoutePlanId).ifPresent(plan -> {
            if ("ACTIVE".equals(plan.status)) { plan.status = "STALE"; routePlans.save(plan); }
        });
    }

    private void normalizeDayOrder(UUID dayId) { saveOrder(items.findByTripDayIdOrderBySortOrder(dayId)); }
    private void saveOrder(List<TripItemEntity> list) {
        list.forEach(item -> item.sortOrder += 1000); items.saveAllAndFlush(list);
        for (int i = 0; i < list.size(); i++) list.get(i).sortOrder = i;
        items.saveAll(list);
    }
    private void touchTrip(TripEntity trip) { trip.updatedAt = OffsetDateTime.now(); trips.save(trip); }
    private TripResponse tripResponse(TripEntity t) { return new TripResponse(t.id, t.city, t.country, t.title, t.startDate, t.dayCount, new Money(t.budgetAmount, t.currency), t.pace, t.travelerCount, splitTags(t.interestTags), t.specialRequirements, t.status, t.tone, t.version, t.createdAt, t.updatedAt); }
    private CityResponse cityResponse(TripCityEntity c) { return new CityResponse(c.id, c.cityName, c.countryCode, c.arrivalDate, c.departureDate, c.sortOrder); }
    private ItemResponse itemResponse(TripItemEntity i, PlaceEntity p) { return new ItemResponse(i.id, i.tripDayId, i.type, i.startTime, i.durationMinutes, i.priority, new Money(i.estimatedCost, i.currency), i.note, i.transportSuggestion, i.locked, i.status, i.sortOrder, placeResponse(p)); }
    private PlaceResponse placeResponse(PlaceEntity p) { return p == null ? null : new PlaceResponse(p.id, p.name, p.englishName, p.category, p.address, p.latitude, p.longitude, p.provider, p.providerPlaceId); }
    private List<String> splitTags(String tags) { return tags == null || tags.isBlank() ? List.of() : Arrays.stream(tags.split(",")).filter(s -> !s.isBlank()).toList(); }
    private String normalizePace(String value) { return switch (value.toUpperCase(Locale.ROOT)) { case "轻松", "RELAXED" -> "RELAXED"; case "紧凑", "FAST" -> "FAST"; default -> "BALANCED"; }; }
    private String normalizeStatus(String value) { return switch (value.toUpperCase(Locale.ROOT)) { case "已完成", "COMPLETED" -> "COMPLETED"; case "即将出发", "UPCOMING" -> "UPCOMING"; case "DRAFT" -> "DRAFT"; default -> "PLANNING"; }; }
    private String normalizeItemStatus(String value) { return switch (value.toUpperCase(Locale.ROOT)) { case "COMPLETED" -> "COMPLETED"; case "SKIPPED" -> "SKIPPED"; default -> "PENDING"; }; }
    private String normalizeCategory(String value) { return switch (value.toUpperCase(Locale.ROOT)) { case "美食", "FOOD" -> "FOOD"; case "酒店", "HOTEL" -> "HOTEL"; case "购物", "SHOPPING" -> "SHOPPING"; default -> "ATTRACTION"; }; }
    private String transportText(String mode, int minutes) { return switch (mode) { case "DRIVING" -> "驾车约 " + minutes + " 分钟"; case "TRANSIT" -> "公共交通约 " + minutes + " 分钟"; case "BICYCLING" -> "骑行约 " + minutes + " 分钟"; default -> "步行约 " + minutes + " 分钟"; }; }
    private String countryName(String code) { return switch (code.toUpperCase(Locale.ROOT)) { case "JP" -> "JAPAN"; case "HK" -> "CHINA"; default -> "CHINA"; }; }
    private String tone(String city) { return switch (city) { case "重庆" -> "#d95f46"; case "上海" -> "#355c55"; case "东京" -> "#546b92"; case "成都" -> "#8b654d"; case "香港" -> "#8a5260"; default -> "#476b63"; }; }
}
