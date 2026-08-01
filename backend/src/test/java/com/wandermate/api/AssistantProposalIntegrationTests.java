package com.wandermate.api;

import com.wandermate.api.domain.ChangeProposalEntity.ProposalStatus;
import com.wandermate.api.config.AgentInternalProperties;
import com.wandermate.api.dto.ProposalDtos.*;
import com.wandermate.api.dto.TripDtos.*;
import com.wandermate.api.repository.AuditEventRepository;
import com.wandermate.api.repository.ChangeProposalRepository;
import com.wandermate.api.service.AssistantProposalService;
import com.wandermate.api.service.TripService;
import com.wandermate.api.support.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest(properties = {
    "wandermate.agent.write-enabled=true",
    "wandermate.agent.complex-planning-enabled=true"
})
class AssistantProposalIntegrationTests {
    @Autowired TripService trips;
    @Autowired AssistantProposalService proposals;
    @Autowired ChangeProposalRepository proposalRepository;
    @Autowired AuditEventRepository audits;
    @Autowired tools.jackson.databind.ObjectMapper mapper;
    @Autowired AgentInternalProperties agentProperties;

    @Test
    void budget_replan_is_pending_then_atomically_deletes_optional_items_once() {
        TripResponse trip = createTrip(1);
        DayResponse day = trips.planner(trip.id()).days().get(0);
        ItemResponse optional = trips.addItem(trip.id(), day.id(), budgetItem("高成本体验", "ATTRACTION", "WANT_TO_GO", 40_000));
        trips.addItem(trip.id(), day.id(), budgetItem("必去景点", "ATTRACTION", "MUST_GO", 10_000));
        long version = trips.get(trip.id()).version();
        var proposal = proposals.createBudgetReplan(trip.id(), new CreateBudgetReplanProposalRequest(
            version, 15_000, "删除高成本可选体验",
            List.of(new BudgetRemovalRequest(optional.id(), day.id(), "优先保留必去地点")),
            mapper.readTree("{\"calculated\":true,\"affectedDayNumbers\":[1],\"legs\":[]}"),
            mapper.readTree("{\"valid\":true,\"targetBudgetMinor\":15000,\"currentActivityMinor\":50000,\"currentTransportMinor\":0,\"removedActivityMinor\":40000,\"proposedActivityMinor\":10000,\"proposedTransportMinor\":0,\"proposedTotalMinor\":10000}")
        ));
        assertThat(proposal.budgetDeltaMinor()).isEqualTo(-40_000);
        assertThat(proposal.operations()).hasSize(1);
        assertThat(trips.planner(trip.id()).days().get(0).items()).hasSize(2);

        var applied = proposals.confirm(trip.id(), proposal.id(), "budget-replan-once");
        assertThat(applied.planner().days().get(0).items()).extracting(value -> value.place().name()).containsExactly("必去景点");
        var duplicate = proposals.confirm(trip.id(), proposal.id(), "budget-replan-once");
        assertThat(duplicate.planner().days().get(0).items()).hasSize(1);
    }

    @Test
    void budget_replan_rejects_must_go_and_hotel_items() {
        TripResponse trip = createTrip(1);
        DayResponse day = trips.planner(trip.id()).days().get(0);
        ItemResponse mustGo = trips.addItem(trip.id(), day.id(), budgetItem("必去景点", "ATTRACTION", "MUST_GO", 10_000));
        ItemResponse hotel = trips.addItem(trip.id(), day.id(), budgetItem("住宿", "HOTEL", "WANT_TO_GO", 20_000));
        long version = trips.get(trip.id()).version();
        for (ItemResponse protectedItem : List.of(mustGo, hotel)) {
            assertThatThrownBy(() -> proposals.createBudgetReplan(trip.id(), new CreateBudgetReplanProposalRequest(
                version, 5_000, "不应删除受保护地点",
                List.of(new BudgetRemovalRequest(protectedItem.id(), day.id(), "测试")),
                mapper.readTree("{\"affectedDayNumbers\":[1],\"legs\":[]}"),
                mapper.readTree("{\"valid\":true,\"targetBudgetMinor\":5000}"))))
                .isInstanceOf(ApiException.class).hasMessageContaining("不能由预算助手删除");
        }
        assertThat(trips.planner(trip.id()).days().get(0).items()).hasSize(2);
    }

    @Test
    void budget_replan_rejects_route_delta_for_the_wrong_day() {
        TripResponse trip = createTrip(2);
        DayResponse day2 = trips.planner(trip.id()).days().get(1);
        ItemResponse optional = trips.addItem(trip.id(), day2.id(), budgetItem("第二天可选体验", "ATTRACTION", "WANT_TO_GO", 20_000));
        long version = trips.get(trip.id()).version();

        assertThatThrownBy(() -> proposals.createBudgetReplan(trip.id(), new CreateBudgetReplanProposalRequest(
            version, 0, "路线差异日期错误",
            List.of(new BudgetRemovalRequest(optional.id(), day2.id(), "测试")),
            mapper.readTree("{\"affectedDayNumbers\":[1],\"legs\":[]}"),
            mapper.readTree("{\"valid\":true,\"targetBudgetMinor\":0}"))))
            .isInstanceOf(ApiException.class).hasMessageContaining("受影响日期");
        assertThat(trips.planner(trip.id()).days().get(1).items()).hasSize(1);
    }

    @Test
    void cross_day_adjustment_is_pending_then_atomically_moves_multiple_items_once() {
        TripResponse trip = createTrip(3);
        PlannerResponse planner = trips.planner(trip.id());
        DayResponse day1 = planner.days().get(0);
        DayResponse day2 = planner.days().get(1);
        DayResponse day3 = planner.days().get(2);
        ItemResponse first = trips.addItem(trip.id(), day1.id(), item("武侯祠"));
        ItemResponse second = trips.addItem(trip.id(), day1.id(), item("锦里"));
        ItemResponse locked = trips.addItem(trip.id(), day2.id(), item("锁定酒店"));
        trips.updateItem(trip.id(), day2.id(), locked.id(),
            new UpdateItemRequest(null, null, null, null, null, null, true, null));
        long version = trips.get(trip.id()).version();

        var proposal = proposals.createCrossDay(trip.id(), new CreateCrossDayProposalRequest(
            version, "将两个景点分散到后两天",
            List.of(
                new CrossDayMoveRequest(first.id(), day1.id(), day2.id(), 0, LocalTime.of(9, 30)),
                new CrossDayMoveRequest(second.id(), day1.id(), day3.id(), 0, LocalTime.of(10, 0))
            ), mapper.readTree("{\"calculated\":true,\"legs\":[]}"),
            mapper.readTree("{\"valid\":true,\"issues\":[]}")
        ));

        assertThat(proposal.operations()).hasSize(2);
        assertThat(proposal.operations()).allSatisfy(value -> assertThat(value.operationType()).isEqualTo("MOVE_ITEM"));
        assertThat(trips.planner(trip.id()).days().get(0).items()).hasSize(2);

        var applied = proposals.confirm(trip.id(), proposal.id(), "cross-day-once");
        assertThat(applied.planner().days().get(0).items()).isEmpty();
        assertThat(applied.planner().days().get(1).items()).extracting(value -> value.place().name())
            .containsExactlyInAnyOrder("锁定酒店", "武侯祠");
        assertThat(applied.planner().days().get(2).items()).extracting(value -> value.place().name()).containsExactly("锦里");

        var duplicate = proposals.confirm(trip.id(), proposal.id(), "cross-day-once");
        assertThat(duplicate.planner().days().stream().mapToInt(day -> day.items().size()).sum()).isEqualTo(3);
    }

    @Test
    void cross_day_adjustment_rejects_locked_items_before_creating_proposal() {
        TripResponse trip = createTrip(2);
        PlannerResponse planner = trips.planner(trip.id());
        DayResponse source = planner.days().get(0);
        DayResponse target = planner.days().get(1);
        ItemResponse item = trips.addItem(trip.id(), source.id(), item("锁定景点"));
        trips.updateItem(trip.id(), source.id(), item.id(),
            new UpdateItemRequest(null, null, null, null, null, null, true, null));
        long version = trips.get(trip.id()).version();

        assertThatThrownBy(() -> proposals.createCrossDay(trip.id(), new CreateCrossDayProposalRequest(
            version, "移动锁定地点",
            List.of(new CrossDayMoveRequest(item.id(), source.id(), target.id(), 0, LocalTime.of(10, 0))),
            mapper.readTree("{}"), mapper.readTree("{\"valid\":true,\"issues\":[]}"))))
            .isInstanceOf(ApiException.class).hasMessageContaining("先手动解锁");
        assertThat(trips.planner(trip.id()).days().get(0).items()).hasSize(1);
        assertThat(trips.planner(trip.id()).days().get(1).items()).isEmpty();
    }

    @Test
    void full_itinerary_is_pending_until_one_atomic_idempotent_confirmation() {
        TripResponse trip = createTrip(2);
        PlannerResponse before = trips.planner(trip.id());
        var request = new CreateFullItineraryProposalRequest(
            before.version(),
            "成都两日完整行程",
            List.of(
                new FullItineraryItemRequest(before.days().get(0).id(), item("武侯祠")),
                new FullItineraryItemRequest(before.days().get(1).id(), item("成都博物馆"))
            ),
            mapper.readTree("{\"calculated\":true,\"legs\":[]}"),
            mapper.readTree("{\"valid\":true,\"issues\":[]}")
        );
        var proposal = proposals.createFullItinerary(trip.id(), request);

        assertThat(proposal.operations()).hasSize(2);
        assertThat(trips.planner(trip.id()).days()).allSatisfy(day -> assertThat(day.items()).isEmpty());

        var applied = proposals.confirm(trip.id(), proposal.id(), "full-itinerary-once");
        assertThat(applied.proposal().status()).isEqualTo("APPLIED");
        assertThat(applied.planner().days().get(0).items()).extracting(value -> value.place().name()).containsExactly("武侯祠");
        assertThat(applied.planner().days().get(1).items()).extracting(value -> value.place().name()).containsExactly("成都博物馆");

        var duplicate = proposals.confirm(trip.id(), proposal.id(), "full-itinerary-once");
        assertThat(duplicate.planner().days().stream().mapToInt(day -> day.items().size()).sum()).isEqualTo(2);
        assertThat(audits.findByTripIdOrderByCreatedAtDesc(trip.id())).hasSize(1);
    }

    @Test
    void disabling_complex_planning_also_blocks_a_previously_created_full_proposal() {
        TripResponse trip = createTrip(1);
        PlannerResponse before = trips.planner(trip.id());
        var proposal = proposals.createFullItinerary(trip.id(), new CreateFullItineraryProposalRequest(
            before.version(), "不会应用的完整行程",
            List.of(new FullItineraryItemRequest(before.days().get(0).id(), item("杜甫草堂"))),
            mapper.readTree("{}"), mapper.readTree("{\"valid\":true,\"issues\":[]}")
        ));

        agentProperties.setComplexPlanningEnabled(false);
        try {
            assertThatThrownBy(() -> proposals.confirm(trip.id(), proposal.id(), "complex-disabled"))
                .isInstanceOf(ApiException.class).hasMessageContaining("复杂规划写入未启用");
        } finally {
            agentProperties.setComplexPlanningEnabled(true);
        }
        assertThat(trips.planner(trip.id()).days().get(0).items()).isEmpty();
    }

    @Test
    void add_requires_confirmation_and_same_idempotency_key_applies_once() {
        TripResponse trip = createTrip(2);
        DayResponse day = trips.planner(trip.id()).days().get(0);
        var proposal = proposals.create(trip.id(), new CreateSimpleProposalRequest(
            "ADD_ITEM", trip.version(), "添加宽窄巷子", null, null, day.id(), 0, LocalTime.of(10, 0), item("宽窄巷子")
        ));
        assertThat(proposal.status()).isEqualTo("PENDING_CONFIRMATION");
        assertThat(trips.planner(trip.id()).days().get(0).items()).isEmpty();

        var applied = proposals.confirm(trip.id(), proposal.id(), "add-once-key");
        long appliedVersion = applied.planner().version();
        assertThat(applied.proposal().status()).isEqualTo("APPLIED");
        assertThat(applied.planner().days().get(0).items()).extracting(value -> value.place().name()).containsExactly("宽窄巷子");

        var duplicate = proposals.confirm(trip.id(), proposal.id(), "add-once-key");
        assertThat(duplicate.planner().version()).isEqualTo(appliedVersion);
        assertThat(duplicate.planner().days().get(0).items()).hasSize(1);
        assertThat(audits.findByTripIdOrderByCreatedAtDesc(trip.id())).hasSize(1);
    }

    @Test
    void move_checks_base_version_and_never_overwrites_newer_trip() {
        TripResponse trip = createTrip(2);
        PlannerResponse planner = trips.planner(trip.id());
        DayResponse source = planner.days().get(0);
        DayResponse target = planner.days().get(1);
        ItemResponse item = trips.addItem(trip.id(), source.id(), item("人民公园"));
        long baseVersion = trips.get(trip.id()).version();
        var proposal = proposals.create(trip.id(), new CreateSimpleProposalRequest(
            "MOVE_ITEM", baseVersion, "移动人民公园到第二天", item.id(), source.id(), target.id(), 0,
            LocalTime.of(9, 0), null
        ));

        trips.updateItem(trip.id(), source.id(), item.id(), new UpdateItemRequest(
            null, null, null, new Money(2_000, "CNY"), null, null, null, null
        ));
        assertThatThrownBy(() -> proposals.confirm(trip.id(), proposal.id(), "stale-move-key"))
            .isInstanceOf(ApiException.class).hasMessageContaining("行程已变化");
        assertThat(proposalRepository.findById(proposal.id())).get()
            .extracting(value -> value.status).isEqualTo(ProposalStatus.CONFLICTED);
        assertThat(trips.planner(trip.id()).days().get(0).items()).hasSize(1);
        assertThat(trips.planner(trip.id()).days().get(1).items()).isEmpty();
    }

    @Test
    void rejection_and_locked_item_protection_do_not_write_trip() {
        TripResponse trip = createTrip(1);
        DayResponse day = trips.planner(trip.id()).days().get(0);
        ItemResponse item = trips.addItem(trip.id(), day.id(), item("武侯祠"));
        long baseVersion = trips.get(trip.id()).version();
        var proposal = proposals.create(trip.id(), new CreateSimpleProposalRequest(
            "DELETE_ITEM", baseVersion, "删除武侯祠", item.id(), day.id(), null, null, null, null
        ));
        var rejected = proposals.reject(trip.id(), proposal.id());
        assertThat(rejected.proposal().status()).isEqualTo("REJECTED");
        assertThat(rejected.planner().version()).isEqualTo(baseVersion);
        assertThat(rejected.planner().days().get(0).items()).hasSize(1);

        trips.updateItem(trip.id(), day.id(), item.id(), new UpdateItemRequest(null, null, null, null, null, null, true, null));
        long lockedVersion = trips.get(trip.id()).version();
        assertThatThrownBy(() -> proposals.create(trip.id(), new CreateSimpleProposalRequest(
            "DELETE_ITEM", lockedVersion, "删除锁定地点", item.id(), day.id(), null, null, null, null
        ))).isInstanceOf(ApiException.class).hasMessageContaining("先手动解锁");
    }

    private TripResponse createTrip(int dayCount) {
        LocalDate start = LocalDate.of(2027, 3, 1);
        return trips.create(new CreateTripRequest("提案测试", start, dayCount, new Money(500_000, "CNY"),
            "BALANCED", 1, List.of(), "", List.of(new CityRequest("成都", "CN", start,
            start.plusDays(dayCount - 1L), 1))));
    }

    private CreateItemRequest item(String name) {
        return new CreateItemRequest(new PlaceRequest(name, name, "ATTRACTION", "测试地址", 30.67, 104.06,
            "USER", null), LocalTime.of(9, 0), 60, "WANT_TO_GO", new Money(0, "CNY"), "", "待规划", false, 0);
    }

    private CreateItemRequest budgetItem(String name, String category, String priority, long amount) {
        return new CreateItemRequest(new PlaceRequest(name, name, category, "测试地址", 30.67, 104.06,
            "USER", null), LocalTime.of(9, 0), 60, priority, new Money(amount, "CNY"), "", "待规划", false, 0);
    }
}
