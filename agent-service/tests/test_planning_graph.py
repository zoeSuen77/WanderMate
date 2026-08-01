from pathlib import Path
from uuid import UUID

from langgraph.checkpoint.memory import InMemorySaver

from app.graph import NODE_SEQUENCE, PlanningWorkflow
from app.graph.state import PlanningState

RUN_ID = "00000000-0000-4000-8000-000000000081"


def initial_state() -> PlanningState:
    return {
        "run_id": RUN_ID,
        "conversation_id": "",
        "user_id": "local-user",
        "trip_id": "00000000-0000-4000-8000-000000000099",
        "user_request": "生成三天重庆行程",
        "trip_context": {
            "itinerary": {
                "version": 7,
                "trip": {"city": "重庆", "dayCount": 3, "budget": {"amount": 500000, "currency": "CNY"}, "pace": "BALANCED"},
                "days": [{"id": "day-1", "dayNumber": 1, "items": [{"place": {"id": "place-1", "name": "洪崖洞"}}]}],
            }
        },
        "constraint_report": {"valid": True, "issues": []},
        "warnings": [],
        "errors": [],
        "completed_nodes": [],
    }


def test_graph_runs_exactly_eight_nodes_and_stops_at_draft_boundary() -> None:
    workflow = PlanningWorkflow(checkpointer=InMemorySaver())
    result = workflow.run(initial_state())

    assert result.state["completed_nodes"] == list(NODE_SEQUENCE)
    assert result.state["workflow_status"] == "AWAITING_HUMAN_CONFIRMATION"
    assert result.state["base_trip_version"] == 7
    assert result.state["proposal_draft"]["draftOnly"] is True
    assert result.state["proposal_draft"]["readyForPersistence"] is False
    assert result.state["proposal_draft"]["operations"] == []
    assert result.checkpoint_id


def test_sqlite_checkpoint_survives_workflow_restart(tmp_path: Path) -> None:
    checkpoint = tmp_path / "planning.sqlite3"
    first = PlanningWorkflow(checkpoint)
    created = first.run(initial_state())
    first.close()

    reopened = PlanningWorkflow(checkpoint)
    restored = reopened.latest_state(RUN_ID)
    reopened.close()

    assert restored is not None
    assert restored.checkpoint_id == created.checkpoint_id
    assert restored.state["completed_nodes"] == list(NODE_SEQUENCE)
    assert restored.state["proposal_draft"]["readyForPersistence"] is False
