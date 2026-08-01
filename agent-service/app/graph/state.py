from typing import Any, TypedDict


class PlanningState(TypedDict, total=False):
    """Serializable state only; it is a workflow checkpoint, never the Trip source of truth."""

    run_id: str
    conversation_id: str
    user_id: str
    trip_id: str
    base_trip_version: int
    user_request: str
    planning_scope: str
    trip_context: dict[str, Any]
    normalized_context: dict[str, Any]
    parsed_requirements: dict[str, Any]
    generated_outline: dict[str, Any]
    verified_places: list[dict[str, Any]]
    prepared_candidates: list[dict[str, Any]]
    prepared_route_results: dict[str, Any]
    proposed_constraint_report: dict[str, Any]
    proposal_payload: dict[str, Any]
    clarification: dict[str, Any] | None
    retrieved_places: list[dict[str, Any]]
    retrieved_documents: list[dict[str, Any]]
    candidates: list[dict[str, Any]]
    route_results: dict[str, Any]
    constraint_report: dict[str, Any]
    proposal_draft: dict[str, Any] | None
    warnings: list[dict[str, Any]]
    errors: list[dict[str, Any]]
    completed_nodes: list[str]
    workflow_status: str
