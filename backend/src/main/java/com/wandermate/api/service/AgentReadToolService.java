package com.wandermate.api.service;

import com.wandermate.api.dto.InternalAgentDtos.*;
import com.wandermate.api.dto.MapDtos.MapPlaceResponse;
import com.wandermate.api.dto.MapDtos.MapRouteResponse;
import com.wandermate.api.dto.TripDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class AgentReadToolService {
    private static final String SOURCE = "BUSINESS_DATABASE";
    private final TripService trips;
    private final MapService maps;

    public AgentReadToolService(TripService trips, MapService maps) {
        this.trips = trips;
        this.maps = maps;
    }

    @Transactional(readOnly = true)
    public AgentContextResponse context(UUID tripId) {
        PlannerResponse itinerary = trips.planner(tripId);
        return new AgentContextResponse(itinerary, budget(itinerary), constraints(itinerary), SOURCE, OffsetDateTime.now());
    }

    @Transactional(readOnly = true)
    public BudgetSummary budget(UUID tripId) { return budget(trips.planner(tripId)); }

    @Transactional(readOnly = true)
    public ConstraintReport constraints(UUID tripId) { return constraints(trips.planner(tripId)); }

    public List<MapPlaceResponse> searchPlaces(PlaceSearchRequest request) {
        return maps.search(request.city(), request.keyword(), request.category());
    }

    public MapRouteResponse calculateRoute(RouteCalculateRequest request) {
        return maps.route(request.toMapRequest());
    }

    private BudgetSummary budget(PlannerResponse itinerary) {
        String currency = itinerary.trip().budget().currency();
        long activity = 0;
        long transport = 0;
        int ignoredCurrencies = 0;
        for (DayResponse day : itinerary.days()) {
            for (ItemResponse item : day.items()) {
                if ("SKIPPED".equals(item.status())) continue;
                if (!currency.equalsIgnoreCase(item.estimatedCost().currency())) ignoredCurrencies++;
                else activity += item.estimatedCost().amount();
            }
            RoutePlanResponse route = day.activeRoutePlan();
            if (route != null && "ACTIVE".equals(route.status())) transport += route.estimatedTransportCost();
        }
        long total = activity + transport;
        long limit = itinerary.trip().budget().amount();
        return new BudgetSummary(itinerary.trip().id(), itinerary.version(), new Amount(limit, currency),
            new Amount(activity, currency), new Amount(transport, currency), new Amount(total, currency),
            new Amount(limit - total, currency), total > limit, ignoredCurrencies);
    }

    private ConstraintReport constraints(PlannerResponse itinerary) {
        List<ConstraintIssue> issues = new ArrayList<>();
        List<UUID> locked = new ArrayList<>();
        BudgetSummary budget = budget(itinerary);
        if (budget.exceeded()) {
            issues.add(issue("BUDGET_EXCEEDED", "ERROR", null, List.of(),
                "预计总支出超过旅行预算 " + (budget.plannedTotalCost().amount() - budget.budget().amount())
                    + " " + budget.budget().currency() + " 分"));
        }
        if (budget.ignoredCurrencyItemCount() > 0) {
            issues.add(issue("CURRENCY_MISMATCH", "ERROR", null, List.of(),
                "有 " + budget.ignoredCurrencyItemCount() + " 个项目币种与旅行预算币种不一致"));
        }
        for (DayResponse day : itinerary.days()) checkDay(day, issues, locked);
        boolean valid = issues.stream().noneMatch(value -> "ERROR".equals(value.severity()));
        return new ConstraintReport(itinerary.trip().id(), itinerary.version(), valid, List.copyOf(issues),
            List.copyOf(locked), SOURCE, OffsetDateTime.now());
    }

    private void checkDay(DayResponse day, List<ConstraintIssue> issues, List<UUID> locked) {
        List<ItemResponse> active = day.items().stream()
            .filter(item -> !"SKIPPED".equals(item.status()))
            .sorted(Comparator.comparing(ItemResponse::startTime).thenComparingInt(ItemResponse::sortOrder))
            .toList();
        for (ItemResponse item : active) {
            if (item.locked()) locked.add(item.id());
            if (outsideWindow(item, day.availableFrom(), day.availableUntil())) {
                issues.add(issue("OUTSIDE_DAY_WINDOW", "ERROR", day.id(), List.of(item.id()),
                    placeName(item) + " 超出当日可用时间"));
            }
            if (item.place() == null || item.place().latitude() == null || item.place().longitude() == null) {
                issues.add(issue("MISSING_COORDINATES", "WARNING", day.id(), List.of(item.id()),
                    placeName(item) + " 缺少坐标，无法精确计算路线"));
            }
        }
        for (int i = 1; i < active.size(); i++) {
            ItemResponse previous = active.get(i - 1);
            ItemResponse current = active.get(i);
            long previousEnd = previous.startTime().toSecondOfDay() + previous.durationMinutes() * 60L;
            if (previousEnd > current.startTime().toSecondOfDay()) {
                issues.add(issue("TIME_OVERLAP", "ERROR", day.id(), List.of(previous.id(), current.id()),
                    previous.place().name() + " 与 " + current.place().name() + " 时间重叠"));
            }
        }
        if (day.activeRoutePlan() != null && !"ACTIVE".equals(day.activeRoutePlan().status())) {
            issues.add(issue("ROUTE_NOT_ACTIVE", "WARNING", day.id(), List.of(), "当日路线已失效或尚未激活"));
        }
    }

    private String placeName(ItemResponse item) {
        return item.place() == null || item.place().name() == null ? "未命名项目" : item.place().name();
    }

    private boolean outsideWindow(ItemResponse item, LocalTime from, LocalTime until) {
        long start = item.startTime().toSecondOfDay();
        long end = start + item.durationMinutes() * 60L;
        return start < from.toSecondOfDay() || end > until.toSecondOfDay();
    }

    private ConstraintIssue issue(String code, String severity, UUID dayId, List<UUID> itemIds, String message) {
        return new ConstraintIssue(code, severity, dayId, itemIds, message);
    }
}
