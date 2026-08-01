package com.wandermate.api.service;

import com.wandermate.api.config.AgentInternalProperties;
import com.wandermate.api.domain.*;
import com.wandermate.api.domain.AgentRunEntity.RunStatus;
import com.wandermate.api.domain.AgentRunEntity.TaskType;
import com.wandermate.api.domain.AuditEventEntity.ActorType;
import com.wandermate.api.domain.AuditEventEntity.EventType;
import com.wandermate.api.domain.ChangeProposalEntity.ProposalStatus;
import com.wandermate.api.domain.ProposalOperationEntity.OperationType;
import com.wandermate.api.domain.ProposalOperationEntity.TargetEntityType;
import com.wandermate.api.dto.ProposalDtos.*;
import com.wandermate.api.dto.TripDtos.CreateItemRequest;
import com.wandermate.api.dto.TripDtos.ItemResponse;
import com.wandermate.api.dto.TripDtos.MoveItemRequest;
import com.wandermate.api.repository.*;
import com.wandermate.api.support.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.*;

@Service
public class AssistantProposalService {
    private static final int MAX_SIMPLE_OPERATIONS = 1;
    private final AgentInternalProperties properties;
    private final TripService trips;
    private final TripRepository tripRepository;
    private final ConversationRepository conversations;
    private final AgentRunRepository runs;
    private final ChangeProposalRepository proposals;
    private final ProposalOperationRepository operations;
    private final IdempotencyRecordRepository idempotency;
    private final AuditEventRepository audits;
    private final ObjectMapper mapper;
    private final ProposalConflictService conflicts;

    public AssistantProposalService(AgentInternalProperties properties, TripService trips,
                                    TripRepository tripRepository, ConversationRepository conversations,
                                    AgentRunRepository runs, ChangeProposalRepository proposals,
                                    ProposalOperationRepository operations, IdempotencyRecordRepository idempotency,
                                    AuditEventRepository audits, ObjectMapper mapper, ProposalConflictService conflicts) {
        this.properties = properties;
        this.trips = trips;
        this.tripRepository = tripRepository;
        this.conversations = conversations;
        this.runs = runs;
        this.proposals = proposals;
        this.operations = operations;
        this.idempotency = idempotency;
        this.audits = audits;
        this.mapper = mapper;
        this.conflicts = conflicts;
    }

    @Transactional
    public SimpleProposalResponse create(UUID tripId, CreateSimpleProposalRequest request) {
        requireWriteEnabled();
        long currentVersion = trips.get(tripId).version();
        if (request.baseTripVersion() != currentVersion) {
            throw new ApiException(HttpStatus.CONFLICT, "TRIP_VERSION_CONFLICT", "行程已变化，请重新发起请求");
        }
        OperationType type = parseAllowedType(request.operationType());
        validateRequest(tripId, type, request);

        ConversationEntity conversation = conversations.findByUserIdAndTripIdOrderByUpdatedAtDesc(TripService.LOCAL_USER_ID, tripId)
            .stream().findFirst().orElseGet(() -> conversations.save(new ConversationEntity(TripService.LOCAL_USER_ID, tripId)));
        AgentRunEntity run = new AgentRunEntity(conversation.id, tripId, currentVersion, TaskType.SIMPLE_TOOL,
            "simple-write-" + UUID.randomUUID());
        run.status = RunStatus.WAITING_CONFIRMATION;
        runs.save(run);

        String canonical = mapper.writeValueAsString(request);
        ChangeProposalEntity proposal = proposals.save(new ChangeProposalEntity(
            run.id, tripId, currentVersion, request.summary().trim(), sha256(canonical)
        ));
        ProposalOperationEntity operation = buildOperation(proposal.id, type, request);
        operations.save(operation);
        return response(proposal, List.of(operation));
    }

    @Transactional
    public SimpleProposalResponse createFullItinerary(UUID tripId, CreateFullItineraryProposalRequest request) {
        requireComplexPlanningEnabled();
        var planner = trips.planner(tripId);
        long currentVersion = planner.version();
        if (request.baseTripVersion() != currentVersion) {
            throw new ApiException(HttpStatus.CONFLICT, "TRIP_VERSION_CONFLICT", "行程已变化，请重新生成完整行程");
        }
        if (planner.days().stream().anyMatch(day -> !day.items().isEmpty())) {
            throw new ApiException(HttpStatus.CONFLICT, "FULL_ITINERARY_REQUIRES_EMPTY_TRIP",
                "完整行程生成仅支持空白行程；已有地点请使用后续的跨日调整能力");
        }
        if (!request.constraintReport().path("valid").asBoolean(false)) {
            invalidFull("候选行程未通过确定性约束校验");
        }

        Set<UUID> validDays = planner.days().stream().map(day -> day.id()).collect(java.util.stream.Collectors.toSet());
        Set<String> placeKeys = new HashSet<>();
        long budgetDeltaMinor = 0;
        for (FullItineraryItemRequest value : request.items()) {
            if (!validDays.contains(value.targetDayId())) invalidFull("提案包含不属于当前旅行的日期");
            String providerId = Optional.ofNullable(value.item().place().providerPlaceId()).orElse("").trim();
            String placeKey = providerId.isBlank()
                ? value.item().place().name().trim().toLowerCase(Locale.ROOT)
                : Optional.ofNullable(value.item().place().provider()).orElse("MAP_PROVIDER") + ":" + providerId;
            if (!placeKeys.add(placeKey)) invalidFull("完整行程不能包含重复地点");
            try {
                budgetDeltaMinor = Math.addExact(budgetDeltaMinor, value.item().estimatedCost().amount());
            } catch (ArithmeticException ex) {
                invalidFull("预算汇总超出允许范围");
            }
        }

        ConversationEntity conversation = conversations.findByUserIdAndTripIdOrderByUpdatedAtDesc(TripService.LOCAL_USER_ID, tripId)
            .stream().findFirst().orElseGet(() -> conversations.save(new ConversationEntity(TripService.LOCAL_USER_ID, tripId)));
        AgentRunEntity run = new AgentRunEntity(conversation.id, tripId, currentVersion, TaskType.ITINERARY_GENERATION,
            "full-itinerary-" + UUID.randomUUID());
        run.status = RunStatus.WAITING_CONFIRMATION;
        runs.save(run);

        String canonical = mapper.writeValueAsString(request);
        ChangeProposalEntity proposal = new ChangeProposalEntity(
            run.id, tripId, currentVersion, request.summary().trim(), sha256(canonical)
        );
        proposal.budgetDeltaMinor = budgetDeltaMinor;
        proposal.routeDeltaJson = boundedJson(request.routeDelta(), "路线差异");
        proposal.constraintReportJson = boundedJson(request.constraintReport(), "约束报告");
        proposals.save(proposal);

        List<ProposalOperationEntity> values = new ArrayList<>();
        for (int index = 0; index < request.items().size(); index++) {
            FullItineraryItemRequest value = request.items().get(index);
            ProposalOperationEntity operation = new ProposalOperationEntity(
                proposal.id, index, OperationType.ADD_ITEM, TargetEntityType.TRIP_DAY, value.targetDayId()
            );
            operation.beforeJson = mapper.writeValueAsString(new OperationSnapshot(null, null, null, null, null, null, null));
            operation.afterJson = mapper.writeValueAsString(new OperationSnapshot(
                null, null, value.targetDayId(), value.item().sortOrder(), value.item().startTime(), value.item(), value.item().place().name()
            ));
            values.add(operation);
        }
        operations.saveAll(values);
        return response(proposal, values);
    }

    @Transactional
    public SimpleProposalResponse createCrossDay(UUID tripId, CreateCrossDayProposalRequest request) {
        requireComplexPlanningEnabled();
        var planner = trips.planner(tripId);
        long currentVersion = planner.version();
        if (request.baseTripVersion() != currentVersion) {
            throw new ApiException(HttpStatus.CONFLICT, "TRIP_VERSION_CONFLICT", "行程已变化，请重新生成跨日调整");
        }
        if (!request.constraintReport().path("valid").asBoolean(false)) {
            invalidCrossDay("跨日调整未通过确定性约束校验");
        }
        Set<UUID> validDays = planner.days().stream().map(day -> day.id()).collect(java.util.stream.Collectors.toSet());
        Set<UUID> itemIds = new HashSet<>();
        List<ItemResponse> currentItems = new ArrayList<>();
        for (CrossDayMoveRequest move : request.moves()) {
            if (!validDays.contains(move.sourceDayId()) || !validDays.contains(move.targetDayId())) {
                invalidCrossDay("跨日调整包含不属于当前旅行的日期");
            }
            if (move.sourceDayId().equals(move.targetDayId())) invalidCrossDay("跨日调整的来源和目标日期不能相同");
            if (!itemIds.add(move.itemId())) invalidCrossDay("同一地点不能重复移动");
            assertUnlocked(tripId, move.sourceDayId(), move.itemId());
            currentItems.add(trips.item(tripId, move.sourceDayId(), move.itemId()));
        }

        ConversationEntity conversation = conversations.findByUserIdAndTripIdOrderByUpdatedAtDesc(TripService.LOCAL_USER_ID, tripId)
            .stream().findFirst().orElseGet(() -> conversations.save(new ConversationEntity(TripService.LOCAL_USER_ID, tripId)));
        AgentRunEntity run = new AgentRunEntity(conversation.id, tripId, currentVersion, TaskType.CROSS_DAY_ADJUSTMENT,
            "cross-day-" + UUID.randomUUID());
        run.status = RunStatus.WAITING_CONFIRMATION;
        runs.save(run);

        ChangeProposalEntity proposal = new ChangeProposalEntity(
            run.id, tripId, currentVersion, request.summary().trim(), sha256(mapper.writeValueAsString(request))
        );
        proposal.budgetDeltaMinor = 0;
        proposal.routeDeltaJson = boundedJson(request.routeDelta(), "路线差异");
        proposal.constraintReportJson = boundedJson(request.constraintReport(), "约束报告");
        proposals.save(proposal);

        List<ProposalOperationEntity> values = new ArrayList<>();
        for (int index = 0; index < request.moves().size(); index++) {
            CrossDayMoveRequest move = request.moves().get(index);
            ItemResponse item = currentItems.get(index);
            ProposalOperationEntity operation = new ProposalOperationEntity(
                proposal.id, index, OperationType.MOVE_ITEM, TargetEntityType.TRIP_ITEM, move.itemId()
            );
            operation.beforeJson = mapper.writeValueAsString(new OperationSnapshot(
                move.itemId(), move.sourceDayId(), null, null, item.startTime(), null, item.place().name()
            ));
            operation.afterJson = mapper.writeValueAsString(new OperationSnapshot(
                move.itemId(), move.sourceDayId(), move.targetDayId(), move.sortOrder(), move.startTime(), null, item.place().name()
            ));
            values.add(operation);
        }
        operations.saveAll(values);
        return response(proposal, values);
    }

    @Transactional
    public SimpleProposalResponse createBudgetReplan(UUID tripId, CreateBudgetReplanProposalRequest request) {
        requireComplexPlanningEnabled();
        var planner = trips.planner(tripId);
        long currentVersion = planner.version();
        if (request.baseTripVersion() != currentVersion) {
            throw new ApiException(HttpStatus.CONFLICT, "TRIP_VERSION_CONFLICT", "行程已变化，请重新生成预算方案");
        }
        JsonNode report = request.constraintReport();
        if (!report.path("valid").asBoolean(false) || report.path("targetBudgetMinor").asLong(-1) != request.targetBudgetMinor()) {
            invalidBudget("预算候选未通过确定性约束校验");
        }
        Map<UUID, Integer> validDays = planner.days().stream().collect(java.util.stream.Collectors.toMap(
            day -> day.id(), day -> day.dayNumber()));
        Set<UUID> itemIds = new HashSet<>();
        Set<Integer> requiredAffectedDays = new HashSet<>();
        List<ItemResponse> currentItems = new ArrayList<>();
        long currentActivity = planner.days().stream().flatMap(day -> day.items().stream())
            .filter(item -> !"SKIPPED".equals(item.status()))
            .filter(item -> planner.trip().budget().currency().equalsIgnoreCase(item.estimatedCost().currency()))
            .mapToLong(item -> item.estimatedCost().amount()).sum();
        long currentTransport = planner.days().stream().map(day -> day.activeRoutePlan()).filter(Objects::nonNull)
            .filter(route -> "ACTIVE".equals(route.status())).mapToLong(route -> route.estimatedTransportCost()).sum();
        long removedActivity = 0;
        for (BudgetRemovalRequest removal : request.removals()) {
            if (!validDays.containsKey(removal.sourceDayId()) || !itemIds.add(removal.itemId())) {
                invalidBudget("预算提案包含无效日期或重复地点");
            }
            requiredAffectedDays.add(validDays.get(removal.sourceDayId()));
            ItemResponse item = trips.item(tripId, removal.sourceDayId(), removal.itemId());
            assertBudgetRemovable(item);
            removedActivity = Math.addExact(removedActivity, item.estimatedCost().amount());
            currentItems.add(item);
        }
        if (!request.routeDelta().path("affectedDayNumbers").isArray()
            || !request.routeDelta().path("legs").isArray()) {
            invalidBudget("预算提案缺少路线差异");
        }
        Set<Integer> affectedDays = new HashSet<>();
        request.routeDelta().path("affectedDayNumbers").valueStream().forEach(value -> affectedDays.add(value.asInt()));
        if (!affectedDays.equals(requiredAffectedDays)) {
            invalidBudget("预算提案的受影响日期与删除地点不一致");
        }
        long proposedTransport = request.routeDelta().path("legs").valueStream()
            .filter(leg -> "TRANSIT".equalsIgnoreCase(leg.path("mode").asText())).mapToLong(ignored -> 300L).sum();
        proposedTransport += planner.days().stream().filter(day -> !affectedDays.contains(day.dayNumber()))
            .map(day -> day.activeRoutePlan()).filter(Objects::nonNull).filter(route -> "ACTIVE".equals(route.status()))
            .mapToLong(route -> route.estimatedTransportCost()).sum();
        long proposedActivity = currentActivity - removedActivity;
        long proposedTotal = Math.addExact(proposedActivity, proposedTransport);
        if (report.path("currentActivityMinor").asLong(-1) != currentActivity
            || report.path("currentTransportMinor").asLong(-1) != currentTransport
            || report.path("removedActivityMinor").asLong(-1) != removedActivity
            || report.path("proposedActivityMinor").asLong(-1) != proposedActivity
            || report.path("proposedTransportMinor").asLong(-1) != proposedTransport
            || report.path("proposedTotalMinor").asLong(-1) != proposedTotal
            || proposedTotal > request.targetBudgetMinor()) {
            invalidBudget("预算差异与当前正式行程不一致");
        }

        ConversationEntity conversation = conversations.findByUserIdAndTripIdOrderByUpdatedAtDesc(TripService.LOCAL_USER_ID, tripId)
            .stream().findFirst().orElseGet(() -> conversations.save(new ConversationEntity(TripService.LOCAL_USER_ID, tripId)));
        AgentRunEntity run = new AgentRunEntity(conversation.id, tripId, currentVersion, TaskType.BUDGET_REPLAN,
            "budget-replan-" + UUID.randomUUID());
        run.status = RunStatus.WAITING_CONFIRMATION;
        runs.save(run);
        ChangeProposalEntity proposal = new ChangeProposalEntity(
            run.id, tripId, currentVersion, request.summary().trim(), sha256(mapper.writeValueAsString(request))
        );
        proposal.budgetDeltaMinor = proposedTotal - (currentActivity + currentTransport);
        proposal.routeDeltaJson = boundedJson(request.routeDelta(), "路线差异");
        proposal.constraintReportJson = boundedJson(report, "约束报告");
        proposals.save(proposal);

        List<ProposalOperationEntity> values = new ArrayList<>();
        for (int index = 0; index < request.removals().size(); index++) {
            BudgetRemovalRequest removal = request.removals().get(index);
            ItemResponse item = currentItems.get(index);
            ProposalOperationEntity operation = new ProposalOperationEntity(
                proposal.id, index, OperationType.DELETE_ITEM, TargetEntityType.TRIP_ITEM, removal.itemId()
            );
            operation.beforeJson = mapper.writeValueAsString(new OperationSnapshot(
                removal.itemId(), removal.sourceDayId(), null, null, item.startTime(), null, item.place().name()
            ));
            operation.afterJson = mapper.writeValueAsString(new OperationSnapshot(
                removal.itemId(), removal.sourceDayId(), null, null, null, null, item.place().name()
            ));
            values.add(operation);
        }
        operations.saveAll(values);
        return response(proposal, values);
    }

    @Transactional(readOnly = true)
    public SimpleProposalResponse get(UUID tripId, UUID proposalId) {
        ChangeProposalEntity proposal = requireProposal(tripId, proposalId);
        return response(proposal, operations.findByProposalIdOrderBySortOrder(proposalId));
    }

    @Transactional
    public ProposalDecisionResponse confirm(UUID tripId, UUID proposalId, String idempotencyKey) {
        requireWriteEnabled();
        if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED", "确认操作需要有效的 Idempotency-Key");
        }
        ChangeProposalEntity proposal = requireProposal(tripId, proposalId);
        String requestHash = sha256(tripId + ":" + proposalId + ":confirm");
        var existing = idempotency.findByIdempotencyKeyAndUserId(idempotencyKey, TripService.LOCAL_USER_ID);
        if (existing.isPresent()) {
            IdempotencyRecordEntity record = existing.get();
            if (!record.requestHash.equals(requestHash)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED", "幂等键已用于其他请求");
            }
            if (record.status == IdempotencyRecordEntity.IdempotencyStatus.COMPLETED) {
                return new ProposalDecisionResponse(response(proposal,
                    operations.findByProposalIdOrderBySortOrder(proposalId)), trips.planner(tripId));
            }
            throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_REQUEST_IN_PROGRESS", "确认请求正在处理");
        }
        if (proposal.status != ProposalStatus.PENDING_CONFIRMATION) {
            throw new ApiException(HttpStatus.CONFLICT, "PROPOSAL_NOT_PENDING", "提案已处理，不能重复确认");
        }
        long versionBefore = trips.get(tripId).version();
        if (versionBefore != proposal.baseTripVersion) {
            conflicts.record(tripId, proposal.id, versionBefore);
            throw new ApiException(HttpStatus.CONFLICT, "TRIP_VERSION_CONFLICT", "行程已变化，提案未应用");
        }
        List<ProposalOperationEntity> proposalOperations = operations.findByProposalIdOrderBySortOrder(proposalId);
        AgentRunEntity run = runs.findById(proposal.agentRunId)
            .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "AGENT_RUN_NOT_FOUND", "提案运行记录不存在"));
        if (run.taskType == TaskType.ITINERARY_GENERATION) {
            requireComplexPlanningEnabled();
            validateFullOperations(tripId, proposalOperations);
        } else if (run.taskType == TaskType.CROSS_DAY_ADJUSTMENT) {
            requireComplexPlanningEnabled();
            validateCrossDayOperations(tripId, proposalOperations);
        } else if (run.taskType == TaskType.BUDGET_REPLAN) {
            requireComplexPlanningEnabled();
            validateBudgetOperations(tripId, proposalOperations);
        } else if (run.taskType == TaskType.SIMPLE_TOOL && proposalOperations.size() == MAX_SIMPLE_OPERATIONS) {
            // Existing single-operation proposal boundary remains unchanged.
        } else {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_SIMPLE_PROPOSAL", "简单提案必须且只能包含一个操作");
        }

        IdempotencyRecordEntity record = new IdempotencyRecordEntity(idempotencyKey, TripService.LOCAL_USER_ID,
            tripId, requestHash, OffsetDateTime.now().plusHours(24));
        idempotency.saveAndFlush(record);
        for (ProposalOperationEntity operation : proposalOperations) apply(tripId, operation);
        tripRepository.flush();
        long versionAfter = trips.get(tripId).version();

        proposal.status = ProposalStatus.APPLIED;
        proposal.decidedAt = OffsetDateTime.now();
        proposal.appliedAt = proposal.decidedAt;
        proposals.save(proposal);
        record.status = IdempotencyRecordEntity.IdempotencyStatus.COMPLETED;
        record.responseSnapshot = "{\"proposalId\":\"" + proposal.id + "\",\"status\":\"APPLIED\"}";
        idempotency.save(record);
        audits.save(new AuditEventEntity(tripId, versionBefore, versionAfter, ActorType.USER,
            TripService.LOCAL_USER_ID.toString(), proposal.id, EventType.PROPOSAL_APPLIED, proposal.summary));
        return new ProposalDecisionResponse(response(proposal, proposalOperations), trips.planner(tripId));
    }

    @Transactional
    public ProposalDecisionResponse reject(UUID tripId, UUID proposalId) {
        ChangeProposalEntity proposal = requireProposal(tripId, proposalId);
        if (proposal.status != ProposalStatus.PENDING_CONFIRMATION) {
            throw new ApiException(HttpStatus.CONFLICT, "PROPOSAL_NOT_PENDING", "提案已处理，不能重复拒绝");
        }
        long version = trips.get(tripId).version();
        proposal.status = ProposalStatus.REJECTED;
        proposal.decidedAt = OffsetDateTime.now();
        proposals.save(proposal);
        audits.save(new AuditEventEntity(tripId, version, version, ActorType.USER,
            TripService.LOCAL_USER_ID.toString(), proposal.id, EventType.PROPOSAL_REJECTED, proposal.summary));
        return new ProposalDecisionResponse(response(proposal,
            operations.findByProposalIdOrderBySortOrder(proposalId)), trips.planner(tripId));
    }

    private void validateRequest(UUID tripId, OperationType type, CreateSimpleProposalRequest request) {
        switch (type) {
            case ADD_ITEM -> {
                if (request.targetDayId() == null || request.item() == null) invalid("添加地点缺少目标日期或地点数据");
            }
            case DELETE_ITEM -> {
                if (request.sourceDayId() == null || request.itemId() == null) invalid("删除地点缺少当前地点上下文");
                assertUnlocked(tripId, request.sourceDayId(), request.itemId());
            }
            case MOVE_ITEM -> {
                if (request.sourceDayId() == null || request.targetDayId() == null || request.itemId() == null) invalid("移动地点缺少来源或目标日期");
                assertUnlocked(tripId, request.sourceDayId(), request.itemId());
            }
            default -> invalid("不支持的简单操作");
        }
    }

    private void assertUnlocked(UUID tripId, UUID dayId, UUID itemId) {
        ItemResponse item = trips.item(tripId, dayId, itemId);
        if (item.locked()) {
            throw new ApiException(HttpStatus.CONFLICT, "LOCKED_ITEM_REQUIRES_MANUAL_EDIT", "锁定地点不能由助手修改，请先手动解锁");
        }
    }

    private ProposalOperationEntity buildOperation(UUID proposalId, OperationType type, CreateSimpleProposalRequest request) {
        TargetEntityType targetType = type == OperationType.ADD_ITEM ? TargetEntityType.TRIP_DAY : TargetEntityType.TRIP_ITEM;
        UUID targetId = type == OperationType.ADD_ITEM ? request.targetDayId() : request.itemId();
        ProposalOperationEntity operation = new ProposalOperationEntity(proposalId, 0, type, targetType, targetId);
        operation.beforeJson = mapper.writeValueAsString(new OperationSnapshot(
            request.itemId(), request.sourceDayId(), null, null, null, null, null
        ));
        operation.afterJson = mapper.writeValueAsString(new OperationSnapshot(
            request.itemId(), request.sourceDayId(), request.targetDayId(), request.sortOrder(), request.startTime(), request.item(),
            request.item() == null ? null : request.item().place().name()
        ));
        return operation;
    }

    private void apply(UUID tripId, ProposalOperationEntity operation) {
        OperationSnapshot before = readSnapshot(operation.beforeJson);
        OperationSnapshot after = readSnapshot(operation.afterJson);
        switch (operation.operationType) {
            case ADD_ITEM -> trips.addItem(tripId, after.targetDayId(), after.item());
            case DELETE_ITEM -> {
                assertUnlocked(tripId, before.sourceDayId(), before.itemId());
                trips.deleteItem(tripId, before.sourceDayId(), before.itemId());
            }
            case MOVE_ITEM -> {
                assertUnlocked(tripId, before.sourceDayId(), before.itemId());
                trips.moveItem(tripId, before.sourceDayId(), before.itemId(), new MoveItemRequest(
                    after.targetDayId(), after.sortOrder() == null ? 0 : after.sortOrder(), after.startTime()
                ));
            }
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "OPERATION_NOT_ALLOWED", "提案包含未允许的写操作");
        }
    }

    private SimpleProposalResponse response(ChangeProposalEntity proposal, List<ProposalOperationEntity> values) {
        List<ProposalOperationResponse> mapped = values.stream().map(operation -> {
            OperationSnapshot before = readSnapshot(operation.beforeJson);
            OperationSnapshot after = readSnapshot(operation.afterJson);
            return new ProposalOperationResponse(operation.operationType.name(), operation.targetEntityId,
                before.sourceDayId(), after.targetDayId(), json(operation.beforeJson), json(operation.afterJson));
        }).toList();
        return new SimpleProposalResponse(proposal.id, proposal.tripId, proposal.baseTripVersion,
            proposal.status.name(), proposal.summary, proposal.budgetDeltaMinor, json(proposal.constraintReportJson),
            mapped, proposal.createdAt, proposal.decidedAt, proposal.appliedAt);
    }

    private ChangeProposalEntity requireProposal(UUID tripId, UUID proposalId) {
        return proposals.findById(proposalId).filter(value -> value.tripId.equals(tripId))
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PROPOSAL_NOT_FOUND", "提案不存在"));
    }

    private OperationType parseAllowedType(String raw) {
        try {
            OperationType type = OperationType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            if (type == OperationType.ADD_ITEM || type == OperationType.DELETE_ITEM || type == OperationType.MOVE_ITEM) return type;
        } catch (IllegalArgumentException ignored) {}
        throw new ApiException(HttpStatus.BAD_REQUEST, "OPERATION_NOT_ALLOWED", "仅允许添加、删除或移动一个地点");
    }

    private void requireWriteEnabled() {
        if (!properties.isWriteEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AGENT_WRITE_DISABLED", "AI 写工具未启用；只读查询仍可使用");
        }
    }

    private void requireComplexPlanningEnabled() {
        requireWriteEnabled();
        if (!properties.isComplexPlanningEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "COMPLEX_PLANNING_DISABLED", "复杂规划写入未启用");
        }
    }

    private void validateFullOperations(UUID tripId, List<ProposalOperationEntity> values) {
        if (values.isEmpty() || values.size() > 42 || values.stream().anyMatch(value -> value.operationType != OperationType.ADD_ITEM)) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_FULL_ITINERARY_PROPOSAL",
                "完整行程提案必须包含 1 到 42 个添加地点操作");
        }
        if (trips.planner(tripId).days().stream().anyMatch(day -> !day.items().isEmpty())) {
            throw new ApiException(HttpStatus.CONFLICT, "FULL_ITINERARY_REQUIRES_EMPTY_TRIP",
                "正式行程已有地点，完整行程提案未应用");
        }
    }

    private void validateCrossDayOperations(UUID tripId, List<ProposalOperationEntity> values) {
        if (values.isEmpty() || values.size() > 42 || values.stream().anyMatch(value -> value.operationType != OperationType.MOVE_ITEM)) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_CROSS_DAY_PROPOSAL",
                "跨日调整提案必须包含 1 到 42 个移动地点操作");
        }
        Set<UUID> validDays = trips.planner(tripId).days().stream().map(day -> day.id())
            .collect(java.util.stream.Collectors.toSet());
        Set<UUID> itemIds = new HashSet<>();
        for (ProposalOperationEntity value : values) {
            OperationSnapshot before = readSnapshot(value.beforeJson);
            OperationSnapshot after = readSnapshot(value.afterJson);
            if (before.itemId() == null || before.sourceDayId() == null || after.targetDayId() == null
                || before.sourceDayId().equals(after.targetDayId()) || !validDays.contains(before.sourceDayId())
                || !validDays.contains(after.targetDayId()) || !itemIds.add(before.itemId())) {
                throw new ApiException(HttpStatus.CONFLICT, "INVALID_CROSS_DAY_PROPOSAL", "跨日调整提案上下文无效");
            }
            assertUnlocked(tripId, before.sourceDayId(), before.itemId());
        }
    }

    private void validateBudgetOperations(UUID tripId, List<ProposalOperationEntity> values) {
        if (values.isEmpty() || values.size() > 42 || values.stream().anyMatch(value -> value.operationType != OperationType.DELETE_ITEM)) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_BUDGET_REPLAN_PROPOSAL",
                "预算重规划提案必须包含 1 到 42 个删除地点操作");
        }
        Set<UUID> itemIds = new HashSet<>();
        for (ProposalOperationEntity value : values) {
            OperationSnapshot before = readSnapshot(value.beforeJson);
            if (before.itemId() == null || before.sourceDayId() == null || !itemIds.add(before.itemId())) {
                throw new ApiException(HttpStatus.CONFLICT, "INVALID_BUDGET_REPLAN_PROPOSAL", "预算重规划提案上下文无效");
            }
            assertBudgetRemovable(trips.item(tripId, before.sourceDayId(), before.itemId()));
        }
    }

    private void assertBudgetRemovable(ItemResponse item) {
        if (item.locked()) {
            throw new ApiException(HttpStatus.CONFLICT, "LOCKED_ITEM_REQUIRES_MANUAL_EDIT", "锁定地点不能由助手修改，请先手动解锁");
        }
        if ("MUST_GO".equalsIgnoreCase(item.priority()) || "HOTEL".equalsIgnoreCase(item.place().category())) {
            throw new ApiException(HttpStatus.CONFLICT, "PROTECTED_BUDGET_ITEM", "必去地点和酒店不能由预算助手删除");
        }
    }

    private String boundedJson(JsonNode value, String label) {
        String json = value == null ? "{}" : mapper.writeValueAsString(value);
        if (json.length() > 16000) invalidFull(label + "过大");
        return json;
    }

    private void invalid(String message) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_SIMPLE_PROPOSAL", message); }
    private void invalidFull(String message) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_FULL_ITINERARY_PROPOSAL", message); }
    private void invalidCrossDay(String message) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CROSS_DAY_PROPOSAL", message); }
    private void invalidBudget(String message) { throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BUDGET_REPLAN_PROPOSAL", message); }
    private JsonNode json(String value) { return value == null ? null : mapper.readTree(value); }
    private OperationSnapshot readSnapshot(String value) { return mapper.readValue(value, OperationSnapshot.class); }
    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) { throw new IllegalStateException("无法计算提案摘要", ex); }
    }

    private record OperationSnapshot(UUID itemId, UUID sourceDayId, UUID targetDayId,
                                     Integer sortOrder, java.time.LocalTime startTime,
                                     CreateItemRequest item, String displayName) {}
}
