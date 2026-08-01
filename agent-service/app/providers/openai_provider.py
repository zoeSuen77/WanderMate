import json
from typing import Any, Protocol

from openai import APIError, AsyncOpenAI

from app.config import Settings
from app.schemas import (
    BudgetReplanRequest,
    CrossDayAdjustmentRequest,
    GeneratedCrossDayAdjustment,
    GeneratedBudgetReplan,
    GeneratedItinerary,
    ItineraryGenerationRequest,
    ProviderRequest,
    ProviderResponse,
)


class ProviderNotConfiguredError(RuntimeError):
    pass


class ProviderRequestError(RuntimeError):
    def __init__(self, message: str, request_id: str | None = None) -> None:
        super().__init__(message)
        self.request_id = request_id


class ResponsesResource(Protocol):
    async def create(self, **kwargs: Any) -> Any: ...
    async def parse(self, **kwargs: Any) -> Any: ...


class ResponsesClient(Protocol):
    responses: ResponsesResource


class OpenAIResponsesProvider:
    def __init__(self, settings: Settings, client: ResponsesClient | None = None) -> None:
        self._settings = settings
        self._client = client

    @property
    def configured(self) -> bool:
        return self._settings.openai_configured

    async def generate_text(self, request: ProviderRequest) -> ProviderResponse:
        if not self.configured:
            raise ProviderNotConfiguredError("OPENAI_API_KEY and OPENAI_MODEL must be configured")

        model_value = self._settings.openai_model
        if model_value is None:
            raise ProviderNotConfiguredError("OPENAI_MODEL must be configured")
        model = model_value.strip()
        client = self._get_client()
        try:
            response = await client.responses.create(
                model=model,
                instructions=request.instructions,
                input=request.input_text,
                store=False,
            )
        except APIError as exc:
            request_id = getattr(exc, "request_id", None)
            raise ProviderRequestError("OpenAI Responses request failed", request_id=request_id) from exc

        return ProviderResponse(
            response_id=response.id,
            request_id=getattr(response, "_request_id", None),
            model=model,
            output_text=response.output_text,
        )

    async def generate_itinerary(self, request: ItineraryGenerationRequest) -> GeneratedItinerary:
        if not self.configured:
            raise ProviderNotConfiguredError("OPENAI_API_KEY and OPENAI_MODEL must be configured")
        model_value = self._settings.openai_model
        if model_value is None:
            raise ProviderNotConfiguredError("OPENAI_MODEL must be configured")
        try:
            response = await self._get_client().responses.parse(
                model=model_value.strip(),
                instructions=(
                    "你是旅行候选方案生成器。只生成地点检索词、日期序号、时间、停留时长、活动预算和说明；"
                    "不得生成坐标、地图 provider ID、路线距离或路线耗时。必须覆盖请求的全部天数，"
                    "每天 1 到 6 个地点，总地点数不得超过 42，日期序号不可重复。"
                    "预算使用最小货币单位，并遵守用户节奏、兴趣和特殊要求。"
                ),
                input=json.dumps(request.model_dump(mode="json"), ensure_ascii=False),
                text_format=GeneratedItinerary,
                store=False,
            )
        except APIError as exc:
            request_id = getattr(exc, "request_id", None)
            raise ProviderRequestError("OpenAI Responses request failed", request_id=request_id) from exc
        parsed = getattr(response, "output_parsed", None)
        if parsed is None:
            raise ProviderRequestError("OpenAI structured itinerary was refused or empty")
        return parsed

    async def generate_budget_replan(self, request: BudgetReplanRequest) -> GeneratedBudgetReplan:
        if not self.configured:
            raise ProviderNotConfiguredError("OPENAI_API_KEY and OPENAI_MODEL must be configured")
        model_value = self._settings.openai_model
        if model_value is None:
            raise ProviderNotConfiguredError("OPENAI_MODEL must be configured")
        try:
            response = await self._get_client().responses.parse(
                model=model_value.strip(),
                instructions=(
                    "你是旅行预算删减候选生成器。只能从输入中选择要删除的 item_id，不得添加、移动、"
                    "改价或改写地点。不得选择 locked=true、priority=MUST_GO 或 category=HOTEL 的地点。"
                    "优先以最少删除数量达到目标预算，并为每个删除项给出简短原因。"
                ),
                input=json.dumps(request.model_dump(mode="json"), ensure_ascii=False),
                text_format=GeneratedBudgetReplan,
                store=False,
            )
        except APIError as exc:
            request_id = getattr(exc, "request_id", None)
            raise ProviderRequestError("OpenAI Responses request failed", request_id=request_id) from exc
        parsed = getattr(response, "output_parsed", None)
        if parsed is None:
            raise ProviderRequestError("OpenAI structured budget replan was refused or empty")
        return parsed

    async def generate_cross_day_adjustment(
        self, request: CrossDayAdjustmentRequest
    ) -> GeneratedCrossDayAdjustment:
        if not self.configured:
            raise ProviderNotConfiguredError("OPENAI_API_KEY and OPENAI_MODEL must be configured")
        model_value = self._settings.openai_model
        if model_value is None:
            raise ProviderNotConfiguredError("OPENAI_MODEL must be configured")
        try:
            response = await self._get_client().responses.parse(
                model=model_value.strip(),
                instructions=(
                    "你是已有行程的跨日调整候选生成器。只能输出移动操作，item_id 必须来自输入，"
                    "不得选择 locked=true 的地点，不得添加、删除或改写地点内容。仅在确有必要时跨日移动，"
                    "目标日期必须来自 day_numbers；每个 item_id 最多出现一次。"
                ),
                input=json.dumps(request.model_dump(mode="json"), ensure_ascii=False),
                text_format=GeneratedCrossDayAdjustment,
                store=False,
            )
        except APIError as exc:
            request_id = getattr(exc, "request_id", None)
            raise ProviderRequestError("OpenAI Responses request failed", request_id=request_id) from exc
        parsed = getattr(response, "output_parsed", None)
        if parsed is None:
            raise ProviderRequestError("OpenAI structured cross-day adjustment was refused or empty")
        return parsed

    def _get_client(self) -> ResponsesClient:
        if self._client is None:
            self._client = self._build_client()
        return self._client

    async def close(self) -> None:
        if self._client is None:
            return
        close = getattr(self._client, "close", None)
        if close is not None:
            await close()
        self._client = None

    def _build_client(self) -> AsyncOpenAI:
        api_key = self._settings.openai_api_key
        if api_key is None:
            raise ProviderNotConfiguredError("OPENAI_API_KEY must be configured")
        return AsyncOpenAI(
            api_key=api_key.get_secret_value(),
            timeout=self._settings.openai_timeout_seconds,
            max_retries=self._settings.openai_max_retries,
        )
