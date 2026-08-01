from enum import StrEnum
from typing import Any
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class _CamelModel(BaseModel):
    model_config = ConfigDict(alias_generator=lambda value: value.split("_")[0] + "".join(part.title() for part in value.split("_")[1:]), populate_by_name=True)


class DependencyStatus(BaseModel):
    configured: bool
    detail: str


class HealthResponse(BaseModel):
    status: str
    service: str
    version: str
    environment: str
    openai: DependencyStatus
    spring_tools: DependencyStatus


class ProviderRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    input_text: str = Field(min_length=1, max_length=20_000)
    instructions: str | None = Field(default=None, max_length=512)


class ProviderResponse(BaseModel):
    response_id: str
    request_id: str | None = None
    model: str
    output_text: str


class ItineraryGenerationRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    user_request: str = Field(min_length=1, max_length=2_000)
    city: str = Field(min_length=1, max_length=100)
    day_count: int = Field(ge=1, le=30)
    budget_minor: int = Field(ge=0)
    currency: str = Field(min_length=1, max_length=10)
    pace: str = Field(min_length=1, max_length=40)
    traveler_count: int = Field(ge=1, le=20)
    interest_tags: list[str] = Field(default_factory=list, max_length=20)
    special_requirements: str = Field(default="", max_length=2_000)


class GeneratedItineraryItem(BaseModel):
    model_config = ConfigDict(extra="forbid")

    place_query: str = Field(min_length=2, max_length=100)
    category: str = Field(pattern="^(ATTRACTION|HOTEL|RESTAURANT|CAFE|SHOPPING|OTHER)$")
    start_time: str = Field(pattern="^([01]\\d|2[0-3]):[0-5]\\d$")
    duration_minutes: int = Field(ge=15, le=480)
    estimated_cost_minor: int = Field(ge=0, le=100_000_000)
    note: str = Field(default="", max_length=500)
    transport_mode: str = Field(default="TRANSIT", pattern="^(WALKING|DRIVING|TRANSIT|BICYCLING)$")


class GeneratedItineraryDay(BaseModel):
    model_config = ConfigDict(extra="forbid")

    day_number: int = Field(ge=1, le=30)
    items: list[GeneratedItineraryItem] = Field(min_length=1, max_length=6)


class GeneratedItinerary(BaseModel):
    model_config = ConfigDict(extra="forbid")

    summary: str = Field(min_length=1, max_length=500)
    days: list[GeneratedItineraryDay] = Field(min_length=1, max_length=30)


class ExistingItineraryItem(BaseModel):
    model_config = ConfigDict(extra="forbid")

    item_id: UUID
    day_number: int = Field(ge=1, le=30)
    name: str = Field(min_length=1, max_length=200)
    start_time: str = Field(pattern="^([01]\\d|2[0-3]):[0-5]\\d$")
    duration_minutes: int = Field(ge=1, le=1440)
    locked: bool


class CrossDayAdjustmentRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    user_request: str = Field(min_length=1, max_length=2_000)
    city: str = Field(min_length=1, max_length=100)
    day_numbers: list[int] = Field(min_length=2, max_length=30)
    items: list[ExistingItineraryItem] = Field(min_length=1, max_length=200)


class GeneratedCrossDayMove(BaseModel):
    model_config = ConfigDict(extra="forbid")

    item_id: UUID
    target_day_number: int = Field(ge=1, le=30)
    start_time: str = Field(pattern="^([01]\\d|2[0-3]):[0-5]\\d$")


class GeneratedCrossDayAdjustment(BaseModel):
    model_config = ConfigDict(extra="forbid")

    summary: str = Field(min_length=1, max_length=500)
    moves: list[GeneratedCrossDayMove] = Field(min_length=1, max_length=42)


class BudgetReplanItem(BaseModel):
    model_config = ConfigDict(extra="forbid")

    item_id: UUID
    day_number: int = Field(ge=1, le=30)
    name: str = Field(min_length=1, max_length=200)
    category: str = Field(min_length=1, max_length=40)
    priority: str = Field(min_length=1, max_length=40)
    cost_minor: int = Field(ge=0)
    locked: bool


class BudgetReplanRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    user_request: str = Field(min_length=1, max_length=2_000)
    target_budget_minor: int = Field(ge=0)
    currency: str = Field(min_length=1, max_length=10)
    current_activity_minor: int = Field(ge=0)
    current_transport_minor: int = Field(ge=0)
    items: list[BudgetReplanItem] = Field(min_length=1, max_length=200)


class GeneratedBudgetRemoval(BaseModel):
    model_config = ConfigDict(extra="forbid")

    item_id: UUID
    reason: str = Field(min_length=1, max_length=200)


class GeneratedBudgetReplan(BaseModel):
    model_config = ConfigDict(extra="forbid")

    summary: str = Field(min_length=1, max_length=500)
    removals: list[GeneratedBudgetRemoval] = Field(min_length=1, max_length=42)


class TaskIntent(StrEnum):
    TRIP_CONTEXT = "TRIP_CONTEXT"
    BUDGET = "BUDGET"
    CONSTRAINTS = "CONSTRAINTS"
    PLACE_SEARCH = "PLACE_SEARCH"
    ROUTE_QUERY = "ROUTE_QUERY"
    WEATHER = "WEATHER"
    KNOWLEDGE = "KNOWLEDGE"
    ADD_ITEM = "ADD_ITEM"
    DELETE_ITEM = "DELETE_ITEM"
    MOVE_ITEM = "MOVE_ITEM"
    COMPLEX_PLANNING = "COMPLEX_PLANNING"
    UNKNOWN = "UNKNOWN"


class TaskStatus(StrEnum):
    COMPLETED = "COMPLETED"
    NEEDS_CLARIFICATION = "NEEDS_CLARIFICATION"
    UNAVAILABLE = "UNAVAILABLE"
    UNSUPPORTED = "UNSUPPORTED"
    FAILED = "FAILED"
    NEEDS_CONFIRMATION = "NEEDS_CONFIRMATION"
    DRAFT_READY = "DRAFT_READY"


class GeoPoint(BaseModel):
    latitude: float = Field(ge=-90, le=90)
    longitude: float = Field(ge=-180, le=180)


class TaskContext(_CamelModel):
    model_config = ConfigDict(alias_generator=_CamelModel.model_config["alias_generator"], populate_by_name=True, extra="forbid")

    city: str | None = Field(default=None, max_length=100)
    selected_day_id: UUID | None = None
    selected_item_id: UUID | None = None
    route_origin: GeoPoint | None = None
    route_destination: GeoPoint | None = None
    travel_mode: str = Field(default="TRANSIT", pattern="^(WALKING|DRIVING|TRANSIT|BICYCLING)$")


class TaskRequest(_CamelModel):
    model_config = ConfigDict(alias_generator=_CamelModel.model_config["alias_generator"], populate_by_name=True, extra="forbid")

    trip_id: UUID
    message: str = Field(min_length=1, max_length=2_000)
    context: TaskContext = Field(default_factory=TaskContext)


class ToolTrace(_CamelModel):
    name: str
    status: str
    source: str | None = None
    detail: str | None = None


class TaskResponse(_CamelModel):
    run_id: UUID
    intent: TaskIntent
    status: TaskStatus
    answer: str
    data: Any = None
    source: str | None = None
    tool_calls: list[ToolTrace] = Field(default_factory=list)
