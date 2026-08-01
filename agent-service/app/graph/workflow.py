from __future__ import annotations

import sqlite3
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from langgraph.checkpoint.base import BaseCheckpointSaver
from langgraph.checkpoint.serde.jsonplus import JsonPlusSerializer
from langgraph.checkpoint.sqlite import SqliteSaver
from langgraph.graph import END, START, StateGraph

from app.graph.state import PlanningState

NODE_SEQUENCE = (
    "load_context",
    "parse_requirements",
    "retrieve_places",
    "generate_candidates",
    "calculate_routes",
    "validate_constraints",
    "build_proposal",
    "human_confirmation",
)


class PlanningWorkflowError(RuntimeError):
    pass


@dataclass(frozen=True)
class PlanningRun:
    state: PlanningState
    checkpoint_id: str


class PlanningWorkflow:
    """Eight-node planning checkpoint; formal Trip writes remain in Spring confirmation."""

    def __init__(
        self,
        checkpoint_path: Path | str | None = None,
        *,
        checkpointer: BaseCheckpointSaver[str] | None = None,
    ) -> None:
        self._connection: sqlite3.Connection | None = None
        if checkpointer is None:
            if checkpoint_path is None:
                raise ValueError("checkpoint_path is required when no checkpointer is supplied")
            path = Path(checkpoint_path)
            path.parent.mkdir(parents=True, exist_ok=True)
            self._connection = sqlite3.connect(path, check_same_thread=False)
            serializer = JsonPlusSerializer(allowed_msgpack_modules=[])
            checkpointer = SqliteSaver(self._connection, serde=serializer)
        self._checkpointer = checkpointer
        self._graph = self._build_graph().compile(checkpointer=checkpointer, name="wandermate-complex-planning")

    def _build_graph(self) -> StateGraph:
        builder = StateGraph(PlanningState)
        builder.add_node("load_context", self._load_context)
        builder.add_node("parse_requirements", self._parse_requirements)
        builder.add_node("retrieve_places", self._retrieve_places)
        builder.add_node("generate_candidates", self._generate_candidates)
        builder.add_node("calculate_routes", self._calculate_routes)
        builder.add_node("validate_constraints", self._validate_constraints)
        builder.add_node("build_proposal", self._build_proposal)
        builder.add_node("human_confirmation", self._human_confirmation)
        builder.add_edge(START, NODE_SEQUENCE[0])
        for current, following in zip(NODE_SEQUENCE, NODE_SEQUENCE[1:]):
            builder.add_edge(current, following)
        builder.add_edge(NODE_SEQUENCE[-1], END)
        return builder

    def run(self, initial_state: PlanningState) -> PlanningRun:
        thread_id = initial_state["run_id"]
        config = {"configurable": {"thread_id": thread_id}}
        try:
            result = self._graph.invoke(initial_state, config)
            snapshot = self._graph.get_state(config)
        except Exception as exc:
            raise PlanningWorkflowError("复杂规划工作流执行失败") from exc
        checkpoint_id = str(snapshot.config.get("configurable", {}).get("checkpoint_id", ""))
        if not checkpoint_id:
            raise PlanningWorkflowError("复杂规划 checkpoint 未保存")
        return PlanningRun(state=result, checkpoint_id=checkpoint_id)

    def latest_state(self, thread_id: str) -> PlanningRun | None:
        snapshot = self._graph.get_state({"configurable": {"thread_id": thread_id}})
        if not snapshot.values:
            return None
        checkpoint_id = str(snapshot.config.get("configurable", {}).get("checkpoint_id", ""))
        return PlanningRun(state=dict(snapshot.values), checkpoint_id=checkpoint_id)

    def close(self) -> None:
        if self._connection is not None:
            self._connection.close()
            self._connection = None

    def _completed(self, state: PlanningState, node: str) -> list[str]:
        return [*state.get("completed_nodes", []), node]

    def _load_context(self, state: PlanningState) -> dict[str, Any]:
        itinerary = state["trip_context"].get("itinerary", {})
        trip = itinerary.get("trip", {})
        return {
            "base_trip_version": int(itinerary.get("version", 0)),
            "normalized_context": {"trip": trip, "days": itinerary.get("days", [])},
            "completed_nodes": self._completed(state, "load_context"),
            "workflow_status": "RUNNING",
        }

    def _parse_requirements(self, state: PlanningState) -> dict[str, Any]:
        trip = state["normalized_context"].get("trip", {})
        requirements = {
            "goal": state["user_request"],
            "scope": state.get("planning_scope", "FULL_ITINERARY"),
            "city": trip.get("city"),
            "dayCount": trip.get("dayCount"),
            "budget": trip.get("budget"),
            "pace": trip.get("pace"),
            "llmUsed": bool(state.get("generated_outline")),
        }
        return {
            "parsed_requirements": requirements,
            "clarification": None,
            "completed_nodes": self._completed(state, "parse_requirements"),
        }

    def _retrieve_places(self, state: PlanningState) -> dict[str, Any]:
        places: list[dict[str, Any]] = list(state.get("verified_places", []))
        if places:
            return {
                "retrieved_places": places,
                "retrieved_documents": [],
                "completed_nodes": self._completed(state, "retrieve_places"),
            }
        for day in state["normalized_context"].get("days", []):
            for item in day.get("items", []):
                place = item.get("place")
                if place:
                    places.append(place)
        return {
            "retrieved_places": places,
            "retrieved_documents": [],
            "completed_nodes": self._completed(state, "retrieve_places"),
        }

    def _generate_candidates(self, state: PlanningState) -> dict[str, Any]:
        prepared = state.get("prepared_candidates")
        if prepared:
            return {
                "candidates": prepared,
                "completed_nodes": self._completed(state, "generate_candidates"),
            }
        candidate = {
            "kind": "SKELETON_DRAFT",
            "days": state["normalized_context"].get("days", []),
            "source": "CURRENT_TRIP_CONTEXT",
            "readyForProposal": False,
        }
        return {
            "candidates": [candidate],
            "completed_nodes": self._completed(state, "generate_candidates"),
        }

    def _calculate_routes(self, state: PlanningState) -> dict[str, Any]:
        if state.get("prepared_route_results"):
            return {
                "route_results": state["prepared_route_results"],
                "completed_nodes": self._completed(state, "calculate_routes"),
            }
        existing = []
        for day in state["normalized_context"].get("days", []):
            route = day.get("activeRoutePlan")
            if route:
                existing.append({"dayId": day.get("id"), "route": route})
        return {
            "route_results": {"mode": "EXISTING_ONLY", "days": existing, "calculated": False},
            "completed_nodes": self._completed(state, "calculate_routes"),
        }

    def _validate_constraints(self, state: PlanningState) -> dict[str, Any]:
        report = dict(state.get("proposed_constraint_report") or state.get("constraint_report") or {"valid": True, "issues": []})
        report["source"] = "SPRING_DETERMINISTIC_TOOL"
        return {
            "constraint_report": report,
            "completed_nodes": self._completed(state, "validate_constraints"),
        }

    def _build_proposal(self, state: PlanningState) -> dict[str, Any]:
        prepared = state.get("proposal_payload")
        if prepared:
            proposal = {
                **prepared,
                "draftId": f"draft-{state['run_id']}",
                "draftOnly": False,
                "readyForPersistence": True,
            }
        else:
            proposal = {
            "draftId": f"draft-{state['run_id']}",
            "draftOnly": True,
            "readyForPersistence": False,
            "baseTripVersion": state["base_trip_version"],
            "summary": "复杂规划八节点骨架草案；尚未调用 LLM、地图候选生成或 Spring 写接口",
            "operations": [],
            }
        return {
            "proposal_draft": proposal,
            "completed_nodes": self._completed(state, "build_proposal"),
        }

    def _human_confirmation(self, state: PlanningState) -> dict[str, Any]:
        warnings = list(state.get("warnings", []))
        if not state.get("proposal_payload"):
            warnings.append({
                "code": "DRAFT_ONLY_NO_WRITE",
                "message": "当前仅为工作流草案，未生成可持久化提案。",
            })
        return {
            "workflow_status": "AWAITING_HUMAN_CONFIRMATION",
            "warnings": warnings,
            "completed_nodes": self._completed(state, "human_confirmation"),
        }
