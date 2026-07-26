package com.wandermate.api.config;

import com.wandermate.api.domain.UserEntity;
import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.repository.*;
import com.wandermate.api.service.TripService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import java.time.*;
import java.util.*;

@Component
public class DataInitializer implements ApplicationRunner {
    private final UserRepository users; private final TripRepository trips; private final TripService service;
    public DataInitializer(UserRepository users, TripRepository trips, TripService service) { this.users = users; this.trips = trips; this.service = service; }

    @Override public void run(ApplicationArguments args) {
        users.findById(TripService.LOCAL_USER_ID).orElseGet(() -> users.save(new UserEntity(TripService.LOCAL_USER_ID, "local@wandermate.app", "旅行家")));
        if (!trips.findByUserIdAndDeletedFalseOrderByStartDateAsc(TripService.LOCAL_USER_ID).isEmpty()) return;
        seed("山城食光漫游", "重庆", "CN", LocalDate.of(2026,8,12), 5, 480000, "UPCOMING",
            List.of(new SeedPlace(1, "解放碑", "Jiefangbei", "ATTRACTION", "09:30", 90, 0, "早上人少，适合拍照"),
                    new SeedPlace(1, "八一好吃街", "Bayi Food Street", "FOOD", "11:30", 60, 12000, "小面、酸辣粉和山城汤圆"),
                    new SeedPlace(1, "洪崖洞", "Hongya Cave", "ATTRACTION", "18:00", 120, 0, "亮灯前到达江对岸"),
                    new SeedPlace(2, "来福士洲际酒店", "InterContinental Raffles City", "HOTEL", "21:00", 60, 76000, "靠近朝天门")));
        seed("海上艺术周末", "上海", "CN", LocalDate.of(2026,9,4), 3, 320000, "PLANNING",
            List.of(new SeedPlace(1, "武康大楼", "Wukang Mansion", "ATTRACTION", "09:00", 60, 0, "法梧树下散步"), new SeedPlace(1, "West Bund Museum", "West Bund Museum", "ATTRACTION", "14:00", 150, 12000, "提前预约特展")));
        seed("东京慢行手记", "东京", "JP", LocalDate.of(2026,10,1), 6, 980000, "PLANNING",
            List.of(new SeedPlace(1, "浅草寺", "Senso-ji", "ATTRACTION", "08:30", 90, 0, "早到避开人流"), new SeedPlace(1, "上野公园", "Ueno Park", "ATTRACTION", "11:00", 120, 0, "雨天去博物馆")));
    }

    private void seed(String title, String city, String country, LocalDate start, int dayCount, long budget, String status, List<SeedPlace> seedPlaces) {
        TripResponse trip = service.create(new CreateTripRequest(title, start, dayCount, new Money(budget, "CNY"), "BALANCED", 2,
            List.of("CITY_WALK", "FOOD"), "", List.of(new CityRequest(city, country, start, start.plusDays(dayCount - 1L), 1))));
        service.update(trip.id(), new UpdateTripRequest(null, null, null, null, null, null, null, null, status));
        PlannerResponse planner = service.planner(trip.id());
        for (SeedPlace seed : seedPlaces) {
            var day = planner.days().stream().filter(d -> d.dayNumber() == seed.day).findFirst().orElseThrow();
            service.addItem(trip.id(), day.id(), new CreateItemRequest(new PlaceRequest(seed.name, seed.english, seed.category, null, null, null),
                LocalTime.parse(seed.time), seed.duration, "WANT_TO_GO", new Money(seed.cost, "CNY"), seed.note, "待规划", false, 0));
        }
    }
    private record SeedPlace(int day, String name, String english, String category, String time, int duration, long cost, String note) {}
}
