import asyncio
from datetime import datetime
from decimal import Decimal, InvalidOperation, ROUND_HALF_UP
import re
from typing import Protocol, Any
from uuid import UUID, uuid4

from app.agent.router import SimpleIntentRouter
from app.graph import PlanningWorkflow, PlanningWorkflowError
from app.graph.state import PlanningState
from app.schemas import (
    BudgetReplanItem,
    BudgetReplanRequest,
    CrossDayAdjustmentRequest,
    ExistingItineraryItem,
    GeneratedCrossDayAdjustment,
    GeneratedBudgetReplan,
    GeneratedItinerary,
    ItineraryGenerationRequest,
    GeoPoint,
    TaskIntent,
    TaskRequest,
    TaskResponse,
    TaskStatus,
    ToolTrace,
)
from app.providers.openai_provider import ProviderNotConfiguredError, ProviderRequestError
from app.tools.spring_client import SpringToolError


class ReadToolClient(Protocol):
    async def get_trip_context(self, trip_id: UUID) -> dict[str, Any]: ...
    async def summarize_budget(self, trip_id: UUID) -> dict[str, Any]: ...
    async def check_constraints(self, trip_id: UUID) -> dict[str, Any]: ...
    async def search_knowledge(self, trip_id: UUID, query: str, limit: int = 5) -> dict[str, Any]: ...
    async def search_places(self, *, city: str, keyword: str, category: str | None = None) -> list[dict[str, Any]]: ...
    async def calculate_route(self, *, origin: Any, destination: Any, mode: str, city: str | None) -> dict[str, Any]: ...
    async def create_simple_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]: ...
    async def create_full_itinerary_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]: ...
    async def create_cross_day_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]: ...
    async def create_budget_replan_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]: ...


class ItineraryProvider(Protocol):
    async def generate_itinerary(self, request: ItineraryGenerationRequest) -> GeneratedItinerary: ...
    async def generate_cross_day_adjustment(self, request: CrossDayAdjustmentRequest) -> GeneratedCrossDayAdjustment: ...
    async def generate_budget_replan(self, request: BudgetReplanRequest) -> GeneratedBudgetReplan: ...


class SimpleTaskService:
    def __init__(
        self,
        tools: ReadToolClient,
        router: SimpleIntentRouter | None = None,
        *,
        planning_workflow: PlanningWorkflow | None = None,
        complex_planning_enabled: bool = False,
        itinerary_provider: ItineraryProvider | None = None,
    ) -> None:
        self._tools = tools
        self._router = router or SimpleIntentRouter()
        self._planning_workflow = planning_workflow
        self._complex_planning_enabled = complex_planning_enabled
        self._itinerary_provider = itinerary_provider

    def close(self) -> None:
        if self._planning_workflow is not None:
            self._planning_workflow.close()

    async def execute(self, request: TaskRequest) -> TaskResponse:
        run_id = uuid4()
        intent = self._router.classify(request.message)
        try:
            if intent is TaskIntent.ADD_ITEM:
                return await self._add_item(run_id, request)
            if intent is TaskIntent.DELETE_ITEM:
                return await self._delete_item(run_id, request)
            if intent is TaskIntent.MOVE_ITEM:
                return await self._move_item(run_id, request)
            if intent is TaskIntent.BUDGET:
                return await self._budget(run_id, request)
            if intent is TaskIntent.CONSTRAINTS:
                return await self._constraints(run_id, request)
            if intent is TaskIntent.TRIP_CONTEXT:
                return await self._trip_context(run_id, request)
            if intent is TaskIntent.PLACE_SEARCH:
                return await self._places(run_id, request)
            if intent is TaskIntent.ROUTE_QUERY:
                return await self._route(run_id, request)
            if intent is TaskIntent.WEATHER:
                return self._weather_unavailable(run_id)
            if intent is TaskIntent.KNOWLEDGE:
                return await self._knowledge(run_id, request)
            if intent is TaskIntent.COMPLEX_PLANNING:
                return await self._complex_planning(run_id, request)
            return TaskResponse(
                run_id=run_id,
                intent=intent,
                status=TaskStatus.NEEDS_CLARIFICATION,
                answer="我目前可以查询行程、预算、冲突、地点、已有路线和天气能力状态。请具体说想查哪一项。",
            )
        except SpringToolError as exc:
            return TaskResponse(
                run_id=run_id,
                intent=intent,
                status=TaskStatus.UNAVAILABLE,
                answer=f"暂时无法完成这项查询：{exc}",
                tool_calls=[ToolTrace(name=self._tool_name(intent), status="FAILED", detail=str(exc))],
            )
        except PlanningWorkflowError as exc:
            return TaskResponse(
                run_id=run_id,
                intent=intent,
                status=TaskStatus.FAILED,
                answer="复杂规划工作流未完成，正式行程没有变化。",
                tool_calls=[ToolTrace(name="run_planning_graph", status="FAILED", detail=str(exc))],
            )
        except (ProviderNotConfiguredError, ProviderRequestError) as exc:
            return TaskResponse(
                run_id=run_id,
                intent=intent,
                status=TaskStatus.UNAVAILABLE,
                answer="AI 行程生成暂时不可用，正式行程没有变化。",
                tool_calls=[ToolTrace(name="generate_itinerary_outline", status="FAILED", source="OPENAI", detail=str(exc))],
            )

    async def _complex_planning(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        if not self._complex_planning_enabled or self._planning_workflow is None:
            return TaskResponse(
                run_id=run_id,
                intent=TaskIntent.COMPLEX_PLANNING,
                status=TaskStatus.UNSUPPORTED,
                answer="复杂规划工作流默认关闭，不会修改正式行程；手动规划和简单助手任务仍可使用。",
            )
        if self._itinerary_provider is None:
            raise ProviderNotConfiguredError("Structured itinerary provider is not configured")
        context = await self._tools.get_trip_context(request.trip_id)
        itinerary = context["itinerary"]
        trip = itinerary["trip"]
        days = itinerary.get("days", [])
        if self._router.is_budget_replan(request.message):
            return await self._budget_replanning(run_id, request, context)
        if any(day.get("items") for day in days):
            return await self._cross_day_planning(run_id, request, context)
        budget = trip["budget"]
        outline = await self._itinerary_provider.generate_itinerary(ItineraryGenerationRequest(
            user_request=request.message,
            city=trip["city"],
            day_count=len(days),
            budget_minor=budget["amount"],
            currency=budget["currency"],
            pace=trip.get("pace") or "BALANCED",
            traveler_count=trip.get("travelerCount") or 1,
            interest_tags=trip.get("interestTags") or [],
            special_requirements=trip.get("specialRequirements") or "",
        ))
        expected_days = {int(day["dayNumber"]) for day in days}
        generated_days = [day.day_number for day in outline.days]
        if set(generated_days) != expected_days or len(generated_days) != len(set(generated_days)):
            return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "生成结果没有完整覆盖旅行天数，请重试。")
        if sum(len(day.items) for day in outline.days) > 42:
            return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "候选地点超过 42 个，请缩小旅行范围后重试。")

        day_by_number = {int(day["dayNumber"]): day for day in days}
        verified: list[dict[str, Any]] = []
        for generated_day in sorted(outline.days, key=lambda value: value.day_number):
            target_day = day_by_number[generated_day.day_number]
            ordered_items = sorted(generated_day.items, key=lambda value: value.start_time)
            for sort_order, generated_item in enumerate(ordered_items):
                matches = await self._tools.search_places(
                    city=trip["city"],
                    keyword=generated_item.place_query,
                    category=generated_item.category,
                )
                place = matches[0] if matches else None
                if not place or place.get("latitude") is None or place.get("longitude") is None:
                    return self._clarify(
                        run_id,
                        TaskIntent.COMPLEX_PLANNING,
                        f"地图未能核验“{generated_item.place_query}”的坐标，请换一个地点或重试。",
                    )
                item = {
                    "place": {
                        "name": place["name"],
                        "englishName": place.get("englishName") or place["name"],
                        "category": place.get("category") or generated_item.category,
                        "address": place.get("address"),
                        "latitude": place["latitude"],
                        "longitude": place["longitude"],
                        "provider": place.get("provider") or "MAP_PROVIDER",
                        "providerPlaceId": place.get("providerPlaceId"),
                    },
                    "startTime": generated_item.start_time,
                    "durationMinutes": generated_item.duration_minutes,
                    "priority": "WANT_TO_GO",
                    "estimatedCost": {
                        "amount": generated_item.estimated_cost_minor,
                        "currency": budget["currency"],
                    },
                    "note": generated_item.note or "由 WanderMate 完整行程提案生成",
                    "transportSuggestion": "已进行路线可行性校验，确认后可生成正式路线",
                    "locked": False,
                    "sortOrder": sort_order,
                }
                verified.append({
                    "dayId": target_day["id"],
                    "dayNumber": generated_day.day_number,
                    "mode": generated_item.transport_mode,
                    "item": item,
                })

        route_results: list[dict[str, Any]] = []
        for day_number in sorted(expected_days):
            day_items = [value for value in verified if value["dayNumber"] == day_number]
            for previous, current in zip(day_items, day_items[1:]):
                origin = previous["item"]["place"]
                destination = current["item"]["place"]
                route = await self._tools.calculate_route(
                    origin=GeoPoint(latitude=origin["latitude"], longitude=origin["longitude"]),
                    destination=GeoPoint(latitude=destination["latitude"], longitude=destination["longitude"]),
                    mode=current["mode"],
                    city=trip["city"],
                )
                route_results.append({
                    "dayNumber": day_number,
                    "from": origin["name"],
                    "to": destination["name"],
                    "provider": route.get("provider"),
                    "mode": route.get("mode"),
                    "durationMinutes": route.get("durationMinutes"),
                    "distanceMeters": route.get("distanceMeters"),
                    "warnings": route.get("warnings") or [],
                })

        constraint_report = self._validate_generated_itinerary(verified, route_results, budget["amount"])
        spring_payload = {
            "baseTripVersion": itinerary["version"],
            "summary": outline.summary,
            "items": [{"targetDayId": value["dayId"], "item": value["item"]} for value in verified],
            "routeDelta": {"calculated": True, "legs": route_results},
            "constraintReport": constraint_report,
        }
        checkpoint_proposal = {
            "baseTripVersion": itinerary["version"],
            "summary": outline.summary,
            "operations": [
                {
                    "operationType": "ADD_ITEM",
                    "targetDayId": value["dayId"],
                    "dayNumber": value["dayNumber"],
                    "placeName": value["item"]["place"]["name"],
                    "startTime": value["item"]["startTime"],
                }
                for value in verified
            ],
        }
        initial: PlanningState = {
            "run_id": str(run_id),
            "conversation_id": "",
            "user_id": "local-user",
            "trip_id": str(request.trip_id),
            "user_request": request.message,
            "trip_context": context,
            "constraint_report": context.get("constraints", {}),
            "generated_outline": outline.model_dump(mode="json"),
            "verified_places": [value["item"]["place"] for value in verified],
            "prepared_candidates": [{"kind": "FULL_ITINERARY", "days": outline.model_dump(mode="json")["days"]}],
            "prepared_route_results": {"mode": "MAP_PROVIDER", "calculated": True, "legs": route_results},
            "proposed_constraint_report": constraint_report,
            "proposal_payload": checkpoint_proposal,
            "warnings": [],
            "errors": [],
            "completed_nodes": [],
        }
        result = await asyncio.to_thread(self._planning_workflow.run, initial)
        state = result.state
        if not constraint_report["valid"]:
            return TaskResponse(
                run_id=run_id,
                intent=TaskIntent.COMPLEX_PLANNING,
                status=TaskStatus.DRAFT_READY,
                answer="候选行程未通过确定性预算或时间校验，没有生成可确认提案。",
                data={
                    "threadId": str(run_id),
                    "checkpointId": result.checkpoint_id,
                    "workflowStatus": state["workflow_status"],
                    "completedNodes": state["completed_nodes"],
                    "constraintReport": constraint_report,
                },
                source="LANGGRAPH_CHECKPOINT",
                tool_calls=[
                    ToolTrace(name="generate_itinerary_outline", status="COMPLETED", source="OPENAI"),
                    ToolTrace(name="search_places", status="COMPLETED", source="MAP_PROVIDER"),
                    ToolTrace(name="calculate_route", status="COMPLETED", source="MAP_PROVIDER"),
                    ToolTrace(name="run_planning_graph", status="COMPLETED", source="LANGGRAPH_CHECKPOINT"),
                ],
            )
        proposal = await self._tools.create_full_itinerary_proposal(request.trip_id, spring_payload)
        return TaskResponse(
            run_id=run_id,
            intent=TaskIntent.COMPLEX_PLANNING,
            status=TaskStatus.NEEDS_CONFIRMATION,
            answer=proposal["summary"] + f"。已核验 {len(verified)} 个地点和 {len(route_results)} 段路线，确认后才会写入行程。",
            data=proposal,
            source="BUSINESS_DATABASE",
            tool_calls=[
                ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE"),
                ToolTrace(name="generate_itinerary_outline", status="COMPLETED", source="OPENAI"),
                ToolTrace(name="search_places", status="COMPLETED", source="MAP_PROVIDER"),
                ToolTrace(name="calculate_route", status="COMPLETED", source="MAP_PROVIDER"),
                ToolTrace(name="check_constraints", status="COMPLETED", source="DETERMINISTIC_TOOL"),
                ToolTrace(name="run_planning_graph", status="COMPLETED", source="LANGGRAPH_CHECKPOINT"),
                ToolTrace(name="create_change_proposal", status="COMPLETED", source="BUSINESS_DATABASE"),
            ],
        )

    async def _budget_replanning(
        self, run_id: UUID, request: TaskRequest, context: dict[str, Any]
    ) -> TaskResponse:
        itinerary = context["itinerary"]
        trip = itinerary["trip"]
        days = itinerary.get("days", [])
        budget = context.get("budget") or {}
        current_activity = int((budget.get("plannedActivityCost") or {}).get("amount") or 0)
        current_transport = int((budget.get("plannedTransportCost") or {}).get("amount") or 0)
        current_total = int((budget.get("plannedTotalCost") or {}).get("amount") or current_activity + current_transport)
        trip_limit = int((budget.get("budget") or trip.get("budget") or {}).get("amount") or 0)
        target = self._budget_target_minor(request.message)
        if target is None:
            if current_total > trip_limit:
                target = trip_limit
            else:
                return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "请说明目标预算，例如“预算控制在 3000 元以内”。")
        target = min(target, trip_limit) if trip_limit > 0 else target
        if current_total <= target:
            return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "当前预计总支出已经不超过目标预算，无需删除地点。")

        item_index: dict[UUID, dict[str, Any]] = {}
        candidates: list[BudgetReplanItem] = []
        for day in days:
            for item in day.get("items", []):
                if str(item.get("status") or "PENDING") == "SKIPPED":
                    continue
                try:
                    item_id = UUID(str(item["id"]))
                except (KeyError, ValueError):
                    continue
                place = item.get("place") or {}
                value = {**item, "sourceDayId": day["id"], "dayNumber": int(day["dayNumber"])}
                item_index[item_id] = value
                candidates.append(BudgetReplanItem(
                    item_id=item_id, day_number=value["dayNumber"], name=str(place.get("name") or "未命名地点"),
                    category=str(place.get("category") or "OTHER"), priority=str(item.get("priority") or "WANT_TO_GO"),
                    cost_minor=int((item.get("estimatedCost") or {}).get("amount") or 0), locked=bool(item.get("locked")),
                ))
        if not candidates:
            return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "当前行程没有可用于预算调整的地点。")

        generated = await self._itinerary_provider.generate_budget_replan(BudgetReplanRequest(
            user_request=request.message, target_budget_minor=target,
            currency=str((trip.get("budget") or {}).get("currency") or "CNY"),
            current_activity_minor=current_activity, current_transport_minor=current_transport, items=candidates,
        ))
        seen: set[UUID] = set()
        removals: list[dict[str, Any]] = []
        affected: set[int] = set()
        for removal in generated.removals:
            item = item_index.get(removal.item_id)
            place = (item or {}).get("place") or {}
            if item is None or removal.item_id in seen:
                return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "AI 返回了无效或重复的地点引用，没有生成预算提案。")
            if item.get("locked") or str(item.get("priority") or "").upper() == "MUST_GO" or str(place.get("category") or "").upper() == "HOTEL":
                return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "预算候选涉及锁定、必去或酒店地点，没有生成提案。")
            seen.add(removal.item_id)
            affected.add(item["dayNumber"])
            removals.append({
                "itemId": str(removal.item_id), "sourceDayId": item["sourceDayId"],
                "dayNumber": item["dayNumber"], "name": place.get("name") or "未命名地点",
                "costMinor": int((item.get("estimatedCost") or {}).get("amount") or 0), "reason": removal.reason,
            })

        layouts: dict[int, list[dict[str, Any]]] = {
            int(day["dayNumber"]): [dict(item) for item in day.get("items", []) if UUID(str(item["id"])) not in seen]
            for day in days
        }
        route_results: list[dict[str, Any]] = []
        proposed_transport = 0
        for day in days:
            day_number = int(day["dayNumber"])
            if day_number not in affected:
                route = day.get("activeRoutePlan") or {}
                if route.get("status") == "ACTIVE":
                    proposed_transport += int(route.get("estimatedTransportCost") or 0)
                continue
            ordered = sorted(layouts[day_number], key=lambda value: (str(value.get("startTime") or "23:59"), int(value.get("sortOrder") or 0)))
            for previous, current in zip(ordered, ordered[1:]):
                origin, destination = previous.get("place") or {}, current.get("place") or {}
                if any(value is None for value in (origin.get("latitude"), origin.get("longitude"), destination.get("latitude"), destination.get("longitude"))):
                    return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "预算调整后的路线包含未定位地点，无法确定性核算交通。")
                route = await self._tools.calculate_route(
                    origin=GeoPoint(latitude=origin["latitude"], longitude=origin["longitude"]),
                    destination=GeoPoint(latitude=destination["latitude"], longitude=destination["longitude"]),
                    mode=request.context.travel_mode, city=trip["city"],
                )
                mode = str(route.get("mode") or request.context.travel_mode).upper()
                if mode == "TRANSIT":
                    proposed_transport += 300
                route_results.append({"dayNumber": day_number, "from": origin.get("name"), "to": destination.get("name"),
                                      "provider": route.get("provider"), "mode": mode,
                                      "durationMinutes": route.get("durationMinutes"), "distanceMeters": route.get("distanceMeters")})

        removed_activity = sum(value["costMinor"] for value in removals)
        proposed_activity = current_activity - removed_activity
        proposed_total = proposed_activity + proposed_transport
        issues = [] if proposed_total <= target else [{
            "code": "TARGET_BUDGET_NOT_MET", "severity": "ERROR",
            "message": f"候选仍超出目标预算 {proposed_total - target} 个最小货币单位",
        }]
        report = {
            "valid": not issues, "issues": issues, "targetBudgetMinor": target,
            "currentActivityMinor": current_activity, "currentTransportMinor": current_transport,
            "currentTotalMinor": current_total, "removedActivityMinor": removed_activity,
            "proposedActivityMinor": proposed_activity, "proposedTransportMinor": proposed_transport,
            "proposedTotalMinor": proposed_total, "budgetDeltaMinor": proposed_total - current_total,
            "source": "DETERMINISTIC_BUDGET_VALIDATOR",
        }
        payload = {
            "baseTripVersion": itinerary["version"], "targetBudgetMinor": target, "summary": generated.summary,
            "removals": [{key: value[key] for key in ("itemId", "sourceDayId", "reason")} for value in removals],
            "routeDelta": {"calculated": True, "affectedDayNumbers": sorted(affected), "legs": route_results},
            "constraintReport": report,
        }
        checkpoint: PlanningState = {
            "run_id": str(run_id), "conversation_id": "", "user_id": "local-user", "trip_id": str(request.trip_id),
            "user_request": request.message, "planning_scope": "BUDGET_REPLAN", "trip_context": context,
            "generated_outline": generated.model_dump(mode="json"),
            "prepared_candidates": [{"kind": "BUDGET_REPLAN", "removals": removals}],
            "prepared_route_results": payload["routeDelta"], "proposed_constraint_report": report,
            "proposal_payload": {"baseTripVersion": itinerary["version"], "summary": generated.summary,
                                 "operations": [{"operationType": "DELETE_ITEM", **value} for value in removals]},
            "warnings": [], "errors": [], "completed_nodes": [],
        }
        result = await asyncio.to_thread(self._planning_workflow.run, checkpoint)
        if not report["valid"]:
            return TaskResponse(
                run_id=run_id, intent=TaskIntent.COMPLEX_PLANNING, status=TaskStatus.DRAFT_READY,
                answer="预算候选没有达到目标金额，没有生成可确认提案。",
                data={"threadId": str(run_id), "checkpointId": result.checkpoint_id, "constraintReport": report},
                source="LANGGRAPH_CHECKPOINT",
                tool_calls=[ToolTrace(name="generate_budget_replan", status="COMPLETED", source="OPENAI"),
                            ToolTrace(name="check_constraints", status="FAILED", source="DETERMINISTIC_TOOL")],
            )
        proposal = await self._tools.create_budget_replan_proposal(request.trip_id, payload)
        return TaskResponse(
            run_id=run_id, intent=TaskIntent.COMPLEX_PLANNING, status=TaskStatus.NEEDS_CONFIRMATION,
            answer=proposal["summary"] + f"。预计节省 {(current_total - proposed_total) / 100:.2f}，确认后才会删除地点。",
            data=proposal, source="BUSINESS_DATABASE",
            tool_calls=[
                ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE"),
                ToolTrace(name="generate_budget_replan", status="COMPLETED", source="OPENAI"),
                ToolTrace(name="calculate_route", status="COMPLETED", source="MAP_PROVIDER"),
                ToolTrace(name="check_constraints", status="COMPLETED", source="DETERMINISTIC_TOOL"),
                ToolTrace(name="run_planning_graph", status="COMPLETED", source="LANGGRAPH_CHECKPOINT"),
                ToolTrace(name="create_change_proposal", status="COMPLETED", source="BUSINESS_DATABASE"),
            ],
        )

    @staticmethod
    def _budget_target_minor(message: str) -> int | None:
        match = re.search(r"(?:预算.{0,10}?(?:降到|控制在?|不超过|以内)|(?:降到|控制在?|不超过)).{0,6}?(\d+(?:\.\d+)?)\s*(万|千|元|块)?", message)
        if not match:
            return None
        try:
            value = Decimal(match.group(1))
        except InvalidOperation:
            return None
        unit = match.group(2) or "元"
        multiplier = {"万": Decimal("1000000"), "千": Decimal("100000"), "元": Decimal("100"), "块": Decimal("100")}[unit]
        return int((value * multiplier).quantize(Decimal("1"), rounding=ROUND_HALF_UP))

    async def _cross_day_planning(
        self, run_id: UUID, request: TaskRequest, context: dict[str, Any]
    ) -> TaskResponse:
        itinerary = context["itinerary"]
        trip = itinerary["trip"]
        days = itinerary.get("days", [])
        if len(days) < 2:
            return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "跨日调整至少需要两天行程。")

        day_by_number = {int(day["dayNumber"]): day for day in days}
        item_index: dict[UUID, dict[str, Any]] = {}
        request_items: list[ExistingItineraryItem] = []
        for day in days:
            for item in day.get("items", []):
                try:
                    item_id = UUID(str(item["id"]))
                except (KeyError, ValueError):
                    continue
                place = item.get("place") or {}
                indexed = {**item, "sourceDayId": day["id"], "sourceDayNumber": int(day["dayNumber"])}
                item_index[item_id] = indexed
                request_items.append(ExistingItineraryItem(
                    item_id=item_id,
                    day_number=int(day["dayNumber"]),
                    name=str(place.get("name") or "未命名地点"),
                    start_time=str(item.get("startTime") or "09:00"),
                    duration_minutes=int(item.get("durationMinutes") or 60),
                    locked=bool(item.get("locked")),
                ))
        if not request_items:
            return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "当前行程没有可调整的地点。")

        adjustment = await self._itinerary_provider.generate_cross_day_adjustment(
            CrossDayAdjustmentRequest(
                user_request=request.message,
                city=trip["city"],
                day_numbers=sorted(day_by_number),
                items=request_items,
            )
        )
        seen: set[UUID] = set()
        prepared_moves: list[dict[str, Any]] = []
        for move in adjustment.moves:
            current = item_index.get(move.item_id)
            target = day_by_number.get(move.target_day_number)
            if current is None or target is None or move.item_id in seen:
                return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "AI 返回了无效或重复的地点引用，没有生成提案。")
            if current.get("locked"):
                return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "调整方案涉及锁定地点；请先手动解锁或修改要求。")
            if current["sourceDayNumber"] == move.target_day_number:
                return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "调整方案没有产生有效的跨日移动，请明确希望调整的日期。")
            seen.add(move.item_id)
            prepared_moves.append({
                "itemId": str(move.item_id),
                "sourceDayId": current["sourceDayId"],
                "sourceDayNumber": current["sourceDayNumber"],
                "targetDayId": target["id"],
                "targetDayNumber": move.target_day_number,
                "startTime": move.start_time,
                "name": (current.get("place") or {}).get("name") or "未命名地点",
            })

        layouts: dict[int, list[dict[str, Any]]] = {
            int(day["dayNumber"]): [dict(item) for item in day.get("items", [])] for day in days
        }
        affected: set[int] = set()
        for move in prepared_moves:
            source_items = layouts[move["sourceDayNumber"]]
            moving = next((item for item in source_items if str(item.get("id")) == move["itemId"]), None)
            if moving is None:
                return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "地点上下文已失效，请刷新行程后重试。")
            source_items.remove(moving)
            moving["startTime"] = move["startTime"]
            layouts[move["targetDayNumber"]].append(moving)
            affected.update((move["sourceDayNumber"], move["targetDayNumber"]))

        for day_number in affected:
            layouts[day_number].sort(key=lambda value: str(value.get("startTime") or "23:59"))
        for move in prepared_moves:
            target_items = layouts[move["targetDayNumber"]]
            move["sortOrder"] = next(
                index for index, item in enumerate(target_items) if str(item.get("id")) == move["itemId"]
            )

        route_results: list[dict[str, Any]] = []
        for day_number in sorted(affected):
            for previous, current in zip(layouts[day_number], layouts[day_number][1:]):
                origin = previous.get("place") or {}
                destination = current.get("place") or {}
                if any(value is None for value in (
                    origin.get("latitude"), origin.get("longitude"),
                    destination.get("latitude"), destination.get("longitude"),
                )):
                    return self._clarify(run_id, TaskIntent.COMPLEX_PLANNING, "受影响日期存在未定位地点，无法安全重算路线。")
                route = await self._tools.calculate_route(
                    origin=GeoPoint(latitude=origin["latitude"], longitude=origin["longitude"]),
                    destination=GeoPoint(latitude=destination["latitude"], longitude=destination["longitude"]),
                    mode=request.context.travel_mode,
                    city=trip["city"],
                )
                route_results.append({
                    "dayNumber": day_number,
                    "from": origin.get("name"), "to": destination.get("name"),
                    "provider": route.get("provider"), "mode": route.get("mode"),
                    "durationMinutes": route.get("durationMinutes"),
                    "distanceMeters": route.get("distanceMeters"),
                    "warnings": route.get("warnings") or [],
                })

        constraint_report = self._validate_adjusted_layout(layouts, affected, route_results)
        spring_payload = {
            "baseTripVersion": itinerary["version"],
            "summary": adjustment.summary,
            "moves": [{key: move[key] for key in (
                "itemId", "sourceDayId", "targetDayId", "sortOrder", "startTime"
            )} for move in prepared_moves],
            "routeDelta": {"calculated": True, "affectedDayNumbers": sorted(affected), "legs": route_results},
            "constraintReport": constraint_report,
        }
        checkpoint_proposal = {
            "baseTripVersion": itinerary["version"], "summary": adjustment.summary,
            "operations": [{"operationType": "MOVE_ITEM", **move} for move in prepared_moves],
        }
        initial: PlanningState = {
            "run_id": str(run_id), "conversation_id": "", "user_id": "local-user",
            "trip_id": str(request.trip_id), "user_request": request.message,
            "planning_scope": "CROSS_DAY_ADJUSTMENT", "trip_context": context,
            "generated_outline": adjustment.model_dump(mode="json"),
            "prepared_candidates": [{"kind": "CROSS_DAY_ADJUSTMENT", "moves": prepared_moves}],
            "prepared_route_results": spring_payload["routeDelta"],
            "proposed_constraint_report": constraint_report, "proposal_payload": checkpoint_proposal,
            "warnings": [], "errors": [], "completed_nodes": [],
        }
        result = await asyncio.to_thread(self._planning_workflow.run, initial)
        if not constraint_report["valid"]:
            return TaskResponse(
                run_id=run_id, intent=TaskIntent.COMPLEX_PLANNING, status=TaskStatus.DRAFT_READY,
                answer="跨日候选未通过确定性时间或路线校验，没有生成可确认提案。",
                data={"threadId": str(run_id), "checkpointId": result.checkpoint_id,
                      "workflowStatus": result.state["workflow_status"], "constraintReport": constraint_report},
                source="LANGGRAPH_CHECKPOINT",
                tool_calls=[
                    ToolTrace(name="generate_cross_day_adjustment", status="COMPLETED", source="OPENAI"),
                    ToolTrace(name="calculate_route", status="COMPLETED", source="MAP_PROVIDER"),
                    ToolTrace(name="run_planning_graph", status="COMPLETED", source="LANGGRAPH_CHECKPOINT"),
                ],
            )
        proposal = await self._tools.create_cross_day_proposal(request.trip_id, spring_payload)
        return TaskResponse(
            run_id=run_id, intent=TaskIntent.COMPLEX_PLANNING, status=TaskStatus.NEEDS_CONFIRMATION,
            answer=proposal["summary"] + f"。将跨日移动 {len(prepared_moves)} 个地点，确认后才会写入行程。",
            data=proposal, source="BUSINESS_DATABASE",
            tool_calls=[
                ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE"),
                ToolTrace(name="generate_cross_day_adjustment", status="COMPLETED", source="OPENAI"),
                ToolTrace(name="calculate_route", status="COMPLETED", source="MAP_PROVIDER"),
                ToolTrace(name="check_constraints", status="COMPLETED", source="DETERMINISTIC_TOOL"),
                ToolTrace(name="run_planning_graph", status="COMPLETED", source="LANGGRAPH_CHECKPOINT"),
                ToolTrace(name="create_change_proposal", status="COMPLETED", source="BUSINESS_DATABASE"),
            ],
        )

    def _validate_adjusted_layout(
        self, layouts: dict[int, list[dict[str, Any]]], affected: set[int], routes: list[dict[str, Any]]
    ) -> dict[str, Any]:
        issues: list[dict[str, Any]] = []
        route_by_leg = {(value["dayNumber"], value["from"], value["to"]): int(value.get("durationMinutes") or 0) for value in routes}
        for day_number in sorted(affected):
            for previous, current in zip(layouts[day_number], layouts[day_number][1:]):
                travel = route_by_leg.get((day_number, previous["place"]["name"], current["place"]["name"]), 0)
                earliest = self._minutes(str(previous.get("startTime") or "09:00")) + int(previous.get("durationMinutes") or 60) + travel
                if earliest > self._minutes(str(current.get("startTime") or "09:00")):
                    issues.append({"code": "TIME_OR_ROUTE_CONFLICT", "severity": "ERROR", "dayNumber": day_number,
                                   "message": f"{previous['place']['name']} 到 {current['place']['name']} 的时间不足"})
        return {"valid": not issues, "issues": issues, "budgetDeltaMinor": 0,
                "source": "DETERMINISTIC_PLANNING_VALIDATOR"}

    def _validate_generated_itinerary(
        self,
        values: list[dict[str, Any]],
        routes: list[dict[str, Any]],
        budget_minor: int,
    ) -> dict[str, Any]:
        issues: list[dict[str, Any]] = []
        planned = sum(value["item"]["estimatedCost"]["amount"] for value in values)
        if planned > budget_minor:
            issues.append({
                "code": "BUDGET_EXCEEDED",
                "severity": "ERROR",
                "message": f"候选活动预算超出旅行预算 {planned - budget_minor} 个最小货币单位",
            })
        route_by_leg = {
            (value["dayNumber"], value["from"], value["to"]): int(value.get("durationMinutes") or 0)
            for value in routes
        }
        for day_number in sorted({value["dayNumber"] for value in values}):
            day_items = [value for value in values if value["dayNumber"] == day_number]
            for previous, current in zip(day_items, day_items[1:]):
                previous_start = self._minutes(previous["item"]["startTime"])
                current_start = self._minutes(current["item"]["startTime"])
                travel = route_by_leg.get((
                    day_number,
                    previous["item"]["place"]["name"],
                    current["item"]["place"]["name"],
                ), 0)
                earliest = previous_start + previous["item"]["durationMinutes"] + travel
                if earliest > current_start:
                    issues.append({
                        "code": "TIME_OR_ROUTE_CONFLICT",
                        "severity": "ERROR",
                        "dayNumber": day_number,
                        "message": f"{previous['item']['place']['name']} 到 {current['item']['place']['name']} 的时间不足",
                    })
        return {
            "valid": not issues,
            "issues": issues,
            "plannedActivityCostMinor": planned,
            "budgetMinor": budget_minor,
            "source": "DETERMINISTIC_PLANNING_VALIDATOR",
        }

    @staticmethod
    def _minutes(value: str) -> int:
        parsed = datetime.strptime(value, "%H:%M")
        return parsed.hour * 60 + parsed.minute

    async def _add_item(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        keyword = self._router.add_keyword(request.message)
        if len(keyword) < 2:
            return self._clarify(run_id, TaskIntent.ADD_ITEM, "请说明要添加的地点，例如‘把宽窄巷子加入今天’。")
        context = await self._tools.get_trip_context(request.trip_id)
        itinerary = context["itinerary"]
        day = self._selected_or_target_day(itinerary, request)
        if not day:
            return self._clarify(run_id, TaskIntent.ADD_ITEM, "找不到目标日期，请说明要加入第几天。")
        city = request.context.city or itinerary["trip"]["city"]
        candidates = await self._tools.search_places(city=city, keyword=keyword)
        if not candidates:
            return self._clarify(run_id, TaskIntent.ADD_ITEM, f"没有找到“{keyword}”，请换一个更具体的地点名称。")
        place = candidates[0]
        item = {
            "place": {
                "name": place["name"], "englishName": place.get("englishName") or place["name"],
                "category": place.get("category") or "ATTRACTION", "address": place.get("address"),
                "latitude": place.get("latitude"), "longitude": place.get("longitude"),
                "provider": place.get("provider") or "MAP_PROVIDER", "providerPlaceId": place.get("providerPlaceId"),
            },
            "startTime": "10:00", "durationMinutes": 90, "priority": "WANT_TO_GO",
            "estimatedCost": {"amount": 0, "currency": itinerary["trip"]["budget"]["currency"]},
            "note": "由 WanderMate 助手提案添加", "transportSuggestion": "待规划",
            "locked": False, "sortOrder": len(day.get("items", [])),
        }
        proposal = await self._tools.create_simple_proposal(request.trip_id, {
            "operationType": "ADD_ITEM", "baseTripVersion": itinerary["version"],
            "summary": f"将{place['name']}添加到 Day {day['dayNumber']}，默认 10:00、停留 90 分钟",
            "targetDayId": day["id"], "sortOrder": len(day.get("items", [])), "startTime": "10:00", "item": item,
        })
        return self._proposal(run_id, TaskIntent.ADD_ITEM, proposal, [
            ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE"),
            ToolTrace(name="search_places", status="COMPLETED", source="MAP_PROVIDER"),
            ToolTrace(name="create_change_proposal", status="COMPLETED", source="BUSINESS_DATABASE"),
        ])

    async def _delete_item(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        if not request.context.selected_item_id or not request.context.selected_day_id:
            return self._clarify(run_id, TaskIntent.DELETE_ITEM, "请先在地图或列表中选择要删除的地点，再让我删除。")
        context = await self._tools.get_trip_context(request.trip_id)
        itinerary = context["itinerary"]
        selected = self._find_item(itinerary, request.context.selected_day_id, request.context.selected_item_id)
        if not selected:
            return self._clarify(run_id, TaskIntent.DELETE_ITEM, "当前选中的地点已经不存在，请刷新后重试。")
        name = (selected.get("place") or {}).get("name") or "当前地点"
        proposal = await self._tools.create_simple_proposal(request.trip_id, {
            "operationType": "DELETE_ITEM", "baseTripVersion": itinerary["version"],
            "summary": f"从行程中删除{name}", "itemId": str(request.context.selected_item_id),
            "sourceDayId": str(request.context.selected_day_id),
        })
        return self._proposal(run_id, TaskIntent.DELETE_ITEM, proposal, [
            ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE"),
            ToolTrace(name="create_change_proposal", status="COMPLETED", source="BUSINESS_DATABASE"),
        ])

    async def _move_item(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        if not request.context.selected_item_id or not request.context.selected_day_id:
            return self._clarify(run_id, TaskIntent.MOVE_ITEM, "请先选择要移动的地点，再说明目标日期。")
        target_number = self._router.target_day_number(request.message)
        if not target_number:
            return self._clarify(run_id, TaskIntent.MOVE_ITEM, "请说明要移动到第几天。")
        context = await self._tools.get_trip_context(request.trip_id)
        itinerary = context["itinerary"]
        target = next((day for day in itinerary.get("days", []) if day.get("dayNumber") == target_number), None)
        selected = self._find_item(itinerary, request.context.selected_day_id, request.context.selected_item_id)
        if not target or not selected:
            return self._clarify(run_id, TaskIntent.MOVE_ITEM, "找不到当前地点或目标日期，请刷新后重试。")
        name = (selected.get("place") or {}).get("name") or "当前地点"
        proposal = await self._tools.create_simple_proposal(request.trip_id, {
            "operationType": "MOVE_ITEM", "baseTripVersion": itinerary["version"],
            "summary": f"将{name}移动到 Day {target_number}", "itemId": str(request.context.selected_item_id),
            "sourceDayId": str(request.context.selected_day_id), "targetDayId": target["id"],
            "sortOrder": len(target.get("items", [])), "startTime": selected.get("startTime"),
        })
        return self._proposal(run_id, TaskIntent.MOVE_ITEM, proposal, [
            ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE"),
            ToolTrace(name="create_change_proposal", status="COMPLETED", source="BUSINESS_DATABASE"),
        ])

    def _selected_or_target_day(self, itinerary: dict[str, Any], request: TaskRequest) -> dict[str, Any] | None:
        days = itinerary.get("days", [])
        number = self._router.target_day_number(request.message)
        if number:
            return next((day for day in days if day.get("dayNumber") == number), None)
        if request.context.selected_day_id:
            return next((day for day in days if str(day.get("id")) == str(request.context.selected_day_id)), None)
        return days[0] if days else None

    def _find_item(self, itinerary: dict[str, Any], day_id: UUID, item_id: UUID) -> dict[str, Any] | None:
        day = next((value for value in itinerary.get("days", []) if str(value.get("id")) == str(day_id)), None)
        return next((item for item in (day or {}).get("items", []) if str(item.get("id")) == str(item_id)), None)

    def _proposal(self, run_id: UUID, intent: TaskIntent, proposal: dict[str, Any], traces: list[ToolTrace]) -> TaskResponse:
        return TaskResponse(run_id=run_id, intent=intent, status=TaskStatus.NEEDS_CONFIRMATION,
            answer=proposal["summary"] + "。确认后才会写入行程。", data=proposal,
            source="BUSINESS_DATABASE", tool_calls=traces)

    def _clarify(self, run_id: UUID, intent: TaskIntent, answer: str) -> TaskResponse:
        return TaskResponse(run_id=run_id, intent=intent, status=TaskStatus.NEEDS_CLARIFICATION, answer=answer)

    async def _budget(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        data = await self._tools.summarize_budget(request.trip_id)
        currency = data["budget"]["currency"]
        planned = data["plannedTotalCost"]["amount"] / 100
        remaining = data["remaining"]["amount"] / 100
        if data["exceeded"]:
            answer = f"当前预计支出 {planned:.2f} {currency}，已超出预算 {abs(remaining):.2f} {currency}。"
        else:
            answer = f"当前预计支出 {planned:.2f} {currency}，预算还剩 {remaining:.2f} {currency}。"
        return self._completed(run_id, TaskIntent.BUDGET, answer, data, "BUSINESS_DATABASE", "summarize_budget")

    async def _constraints(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        data = await self._tools.check_constraints(request.trip_id)
        issues = data.get("issues", [])
        if data.get("valid"):
            answer = "当前行程没有发现阻断性时间或预算冲突。"
        else:
            summary = "；".join(issue["message"] for issue in issues[:3])
            answer = f"当前发现 {len(issues)} 个约束问题：{summary}"
        return self._completed(run_id, TaskIntent.CONSTRAINTS, answer, data, "BUSINESS_DATABASE", "check_constraints")

    async def _trip_context(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        data = await self._tools.get_trip_context(request.trip_id)
        itinerary = data["itinerary"]
        trip = itinerary["trip"]
        days = itinerary.get("days", [])
        item_count = sum(len(day.get("items", [])) for day in days)
        answer = f"{trip['title']}目前有 {len(days)} 天、{item_count} 个行程地点。"
        return self._completed(run_id, TaskIntent.TRIP_CONTEXT, answer, data, "BUSINESS_DATABASE", "get_trip_context")

    async def _knowledge(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        data = await self._tools.search_knowledge(request.trip_id, request.message, 5)
        snippets = data.get("snippets") or []
        if not snippets:
            answer = "没有在这个旅行已导入的资料中找到相关内容。我不会补写资料里不存在的信息。"
        else:
            citations = "；".join(
                f"《{item['fileName']}》{item['section']}：{item['text']}" for item in snippets[:3]
            )
            answer = "以下内容来自你上传的资料，仅作为参考，不会覆盖实时地图或正式行程数据：" + citations
        return self._completed(run_id, TaskIntent.KNOWLEDGE, answer, data, "RAG", "retrieve_user_documents")

    async def _places(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        keyword = self._router.place_keyword(request.message)
        if len(keyword) < 2:
            return TaskResponse(
                run_id=run_id,
                intent=TaskIntent.PLACE_SEARCH,
                status=TaskStatus.NEEDS_CLARIFICATION,
                answer="请补充至少两个字的地点关键词，例如“火锅”或“博物馆”。",
            )
        city = request.context.city
        traces: list[ToolTrace] = []
        if not city:
            context = await self._tools.get_trip_context(request.trip_id)
            city = context["itinerary"]["trip"]["city"]
            traces.append(ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE"))
        data = await self._tools.search_places(city=city, keyword=keyword)
        traces.append(ToolTrace(name="search_places", status="COMPLETED", source="MAP_PROVIDER"))
        names = "、".join(item["name"] for item in data[:5])
        answer = f"在{city}找到 {len(data)} 个结果" + (f"：{names}" if names else "。")
        return TaskResponse(
            run_id=run_id,
            intent=TaskIntent.PLACE_SEARCH,
            status=TaskStatus.COMPLETED,
            answer=answer,
            data=data,
            source="MAP_PROVIDER",
            tool_calls=traces,
        )

    async def _route(self, run_id: UUID, request: TaskRequest) -> TaskResponse:
        if request.context.route_origin and request.context.route_destination:
            data = await self._tools.calculate_route(
                origin=request.context.route_origin,
                destination=request.context.route_destination,
                mode=request.context.travel_mode,
                city=request.context.city,
            )
            answer = (
                f"{data['mode']} 预计 {data['durationMinutes']} 分钟，"
                f"约 {data['distanceMeters'] / 1000:.1f} 公里。"
            )
            return self._completed(run_id, TaskIntent.ROUTE_QUERY, answer, data, data["provider"], "calculate_route")

        context = await self._tools.get_trip_context(request.trip_id)
        days = context["itinerary"].get("days", [])
        selected = str(request.context.selected_day_id) if request.context.selected_day_id else None
        day = next((item for item in days if str(item.get("id")) == selected), None) if selected else None
        day = day or (days[0] if days else None)
        route = day.get("activeRoutePlan") if day else None
        if not route:
            return TaskResponse(
                run_id=run_id,
                intent=TaskIntent.ROUTE_QUERY,
                status=TaskStatus.NEEDS_CLARIFICATION,
                answer="当前日期还没有有效路线。请先在规划页生成路线，或选择起点和终点后再查询。",
                data=context,
                source="BUSINESS_DATABASE",
                tool_calls=[ToolTrace(name="get_trip_context", status="COMPLETED", source="BUSINESS_DATABASE")],
            )
        answer = (
            f"Day {day['dayNumber']} 当前路线约 {route['distanceMeters'] / 1000:.1f} 公里，"
            f"通勤 {route['travelMinutes']} 分钟。"
        )
        return self._completed(run_id, TaskIntent.ROUTE_QUERY, answer, route, "BUSINESS_DATABASE", "get_trip_context")

    def _weather_unavailable(self, run_id: UUID) -> TaskResponse:
        return TaskResponse(
            run_id=run_id,
            intent=TaskIntent.WEATHER,
            status=TaskStatus.UNAVAILABLE,
            answer="天气供应商尚未配置，因此我不能提供或编造实时天气；配置天气 API 后才能查询。",
            source=None,
            tool_calls=[ToolTrace(name="get_weather", status="UNAVAILABLE", detail="WEATHER_PROVIDER_NOT_CONFIGURED")],
        )

    def _completed(
        self,
        run_id: UUID,
        intent: TaskIntent,
        answer: str,
        data: Any,
        source: str,
        tool_name: str,
    ) -> TaskResponse:
        return TaskResponse(
            run_id=run_id,
            intent=intent,
            status=TaskStatus.COMPLETED,
            answer=answer,
            data=data,
            source=source,
            tool_calls=[ToolTrace(name=tool_name, status="COMPLETED", source=source)],
        )

    def _tool_name(self, intent: TaskIntent) -> str:
        return {
            TaskIntent.BUDGET: "summarize_budget",
            TaskIntent.CONSTRAINTS: "check_constraints",
            TaskIntent.TRIP_CONTEXT: "get_trip_context",
            TaskIntent.PLACE_SEARCH: "search_places",
            TaskIntent.ROUTE_QUERY: "calculate_route",
            TaskIntent.WEATHER: "get_weather",
            TaskIntent.KNOWLEDGE: "retrieve_user_documents",
        }.get(intent, "unknown")
