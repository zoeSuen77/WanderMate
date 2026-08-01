from contextlib import asynccontextmanager
from typing import AsyncIterator

from fastapi import FastAPI

from app.agent.service import SimpleTaskService
from app.config import Settings, get_settings
from app.graph import PlanningWorkflow
from app.providers.openai_provider import OpenAIResponsesProvider
from app.schemas import DependencyStatus, HealthResponse, TaskRequest, TaskResponse
from app.tools.spring_client import SpringToolClient

SERVICE_VERSION = "0.3.0"


def create_app(
    settings: Settings | None = None,
    task_service: SimpleTaskService | None = None,
) -> FastAPI:
    active_settings = settings or get_settings()
    tools = None if task_service else SpringToolClient(active_settings)
    workflow = None
    provider = None
    if task_service is None and active_settings.complex_planning_enabled:
        workflow = PlanningWorkflow(active_settings.langgraph_checkpoint_path)
        provider = OpenAIResponsesProvider(active_settings)
    active_task_service = task_service or SimpleTaskService(
        tools,
        planning_workflow=workflow,
        complex_planning_enabled=active_settings.complex_planning_enabled,
        itinerary_provider=provider,
    )

    @asynccontextmanager
    async def lifespan(_: FastAPI) -> AsyncIterator[None]:
        yield
        active_task_service.close()
        if tools:
            await tools.close()
        if provider:
            await provider.close()

    app = FastAPI(
        title="WanderMate Agent Service",
        version=SERVICE_VERSION,
        docs_url="/docs" if active_settings.service_environment == "local" else None,
        redoc_url=None,
        lifespan=lifespan,
    )

    @app.get("/health", response_model=HealthResponse)
    async def health() -> HealthResponse:
        return HealthResponse(
            status="ok",
            service=active_settings.service_name,
            version=SERVICE_VERSION,
            environment=active_settings.service_environment,
            openai=DependencyStatus(
                configured=active_settings.openai_configured,
                detail="configured" if active_settings.openai_configured else "OPENAI_API_KEY or OPENAI_MODEL is not configured",
            ),
            spring_tools=DependencyStatus(
                configured=active_settings.spring_tools_configured,
                detail="configured" if active_settings.spring_tools_configured else "WANDERMATE_AGENT_INTERNAL_TOKEN is not configured",
            ),
        )

    @app.post("/v1/tasks", response_model=TaskResponse)
    async def execute_task(request: TaskRequest) -> TaskResponse:
        return await active_task_service.execute(request)

    return app


app = create_app()
