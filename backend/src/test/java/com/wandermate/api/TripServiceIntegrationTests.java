package com.wandermate.api;

import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.service.TripService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class TripServiceIntegrationTests {
    @Autowired TripService service;

    @Test
    void createsTripAddsItemAndGeneratesRoute() {
        LocalDate start = LocalDate.of(2026, 10, 1);
        TripResponse trip = service.create(new CreateTripRequest(
            "杭州秋日三日游", start, 3, new Money(500_000, "CNY"),
            "BALANCED", 2, List.of("人文", "美食"), "少走楼梯",
            List.of(new CityRequest("杭州", "CN", start, start.plusDays(2), 1))
        ));

        PlannerResponse planner = service.planner(trip.id());
        assertThat(planner.days()).hasSize(3);

        DayResponse firstDay = planner.days().get(0);
        ItemResponse item = service.addItem(trip.id(), firstDay.id(), new CreateItemRequest(
            new PlaceRequest("西湖", "West Lake", "ATTRACTION", "杭州市西湖区", 30.25, 120.15),
            LocalTime.of(9, 0), 120, "MUST_GO", new Money(0, "CNY"),
            "沿湖散步", "地铁后步行", true, 0
        ));
        assertThat(item.place().name()).isEqualTo("西湖");

        ItemResponse second = service.addItem(trip.id(), firstDay.id(), new CreateItemRequest(
            new PlaceRequest("灵隐寺", "Lingyin Temple", "ATTRACTION", "杭州市西湖区", 30.24, 120.10,
                "AMAP", "TEST-LINGYIN"), LocalTime.of(13, 0), 90, "WANT_TO_GO",
            new Money(7_500, "CNY"), "提前预约", "待规划", false, 1
        ));

        RoutePlanResponse route = service.generateRoute(trip.id(), firstDay.id(),
            new GenerateRouteRequest(List.of("WALKING", "TRANSIT"), "TIME", LocalTime.of(9, 0), false, true));
        assertThat(route.orderedItemIds()).containsExactlyInAnyOrder(item.id(), second.id());
        assertThat(route.status()).isEqualTo("ACTIVE");
        assertThat(service.overview(trip.id()).placeCount()).isEqualTo(2);

        service.updateItem(trip.id(), firstDay.id(), second.id(),
            new UpdateItemRequest(null, 120, null, null, null, null, null, null));
        assertThat(service.planner(trip.id()).days().get(0).activeRoutePlan().status()).isEqualTo("STALE");
        assertThat(service.routeHistory(trip.id(), firstDay.id())).hasSize(1);

        DayResponse secondDay = service.planner(trip.id()).days().get(1);
        ItemResponse moved = service.moveItem(trip.id(), firstDay.id(), second.id(),
            new MoveItemRequest(secondDay.id(), 0, LocalTime.of(10, 0)));
        assertThat(moved.dayId()).isEqualTo(secondDay.id());
        assertThat(service.planner(trip.id()).days().get(1).items()).extracting(ItemResponse::id).contains(second.id());

        assertThatThrownBy(() -> service.addItem(trip.id(), firstDay.id(), new CreateItemRequest(
            new PlaceRequest("灵隐寺", "Lingyin Temple", "ATTRACTION", "杭州市西湖区", 30.24, 120.10,
                "AMAP", "TEST-LINGYIN"), LocalTime.of(15, 0), 60, "OPTIONAL",
            new Money(0, "CNY"), "重复", "待规划", false, 1
        ))).hasMessageContaining("已经在当前旅行中");
    }
    @Test
    void reactivatesOnlyCompatibleRouteHistory() {
        LocalDate start = LocalDate.of(2026, 11, 1);
        TripResponse trip = service.create(new CreateTripRequest(
            "南京路线历史测试", start, 1, new Money(200_000, "CNY"),
            "BALANCED", 1, List.of("人文"), "",
            List.of(new CityRequest("南京", "CN", start, start, 1))
        ));
        DayResponse day = service.planner(trip.id()).days().get(0);
        ItemResponse firstItem = service.addItem(trip.id(), day.id(), new CreateItemRequest(
            new PlaceRequest("中山陵", "Sun Yat-sen Mausoleum", "ATTRACTION", "南京市玄武区", 32.064, 118.848),
            LocalTime.of(9, 0), 90, "MUST_GO", new Money(0, "CNY"), "", "待规划", false, 0
        ));
        ItemResponse secondItem = service.addItem(trip.id(), day.id(), new CreateItemRequest(
            new PlaceRequest("明孝陵", "Ming Xiaoling", "ATTRACTION", "南京市玄武区", 32.058, 118.835),
            LocalTime.of(11, 0), 90, "WANT_TO_GO", new Money(7_000, "CNY"), "", "待规划", false, 1
        ));
        GenerateRouteRequest request = new GenerateRouteRequest(
            List.of("WALKING"), "TIME", LocalTime.of(9, 0), false, true);
        RoutePlanResponse firstPlan = service.generateRoute(trip.id(), day.id(), request);
        RoutePlanResponse secondPlan = service.generateRoute(trip.id(), day.id(), request);

        RoutePlanResponse historical = service.routeHistory(trip.id(), day.id()).stream()
            .filter(plan -> plan.id().equals(firstPlan.id())).findFirst().orElseThrow();
        assertThat(historical.activatable()).isTrue();

        RoutePlanResponse activated = service.activateRoute(trip.id(), day.id(), firstPlan.id());
        assertThat(activated.status()).isEqualTo("ACTIVE");
        assertThat(service.planner(trip.id()).days().get(0).activeRoutePlanId()).isEqualTo(firstPlan.id());

        service.updateItem(trip.id(), day.id(), secondItem.id(),
            new UpdateItemRequest(null, 120, null, null, null, null, null, null));
        assertThatThrownBy(() -> service.activateRoute(trip.id(), day.id(), secondPlan.id()))
            .hasMessageContaining("已变化");
        assertThat(service.planner(trip.id()).days().get(0).items())
            .extracting(ItemResponse::id).containsExactlyInAnyOrder(firstItem.id(), secondItem.id());
    }

}
