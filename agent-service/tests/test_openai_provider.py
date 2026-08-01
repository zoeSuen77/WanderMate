from types import SimpleNamespace

import pytest
from pydantic import SecretStr

from app.config import Settings
from app.providers.openai_provider import OpenAIResponsesProvider, ProviderNotConfiguredError
from app.schemas import (
    BudgetReplanItem, BudgetReplanRequest, CrossDayAdjustmentRequest, ExistingItineraryItem,
    GeneratedBudgetReplan, GeneratedCrossDayAdjustment,
    GeneratedItinerary, ItineraryGenerationRequest, ProviderRequest,
)


class FakeResponses:
    def __init__(self) -> None:
        self.calls: list[dict[str, object]] = []
        self.parse_calls: list[dict[str, object]] = []

    async def create(self, **kwargs: object) -> object:
        self.calls.append(kwargs)
        return SimpleNamespace(
            id="resp_test_123",
            _request_id="req_test_456",
            output_text="这是测试回答",
        )

    async def parse(self, **kwargs: object) -> object:
        self.parse_calls.append(kwargs)
        if kwargs.get("text_format") is GeneratedCrossDayAdjustment:
            return SimpleNamespace(output_parsed=GeneratedCrossDayAdjustment.model_validate({
                "summary": "调整两天安排",
                "moves": [{"item_id": "00000000-0000-4000-8000-000000000020",
                           "target_day_number": 2, "start_time": "10:00"}],
            }))
        if kwargs.get("text_format") is GeneratedBudgetReplan:
            return SimpleNamespace(output_parsed=GeneratedBudgetReplan.model_validate({
                "summary": "删除一个可选景点",
                "removals": [{"item_id": "00000000-0000-4000-8000-000000000020", "reason": "费用较高"}],
            }))
        return SimpleNamespace(
            output_parsed=GeneratedItinerary.model_validate({
                "summary": "成都一日",
                "days": [{"day_number": 1, "items": [{
                    "place_query": "武侯祠", "category": "ATTRACTION", "start_time": "09:00",
                    "duration_minutes": 90, "estimated_cost_minor": 5000, "note": "", "transport_mode": "TRANSIT",
                }]}],
            })
        )


class FakeClient:
    def __init__(self) -> None:
        self.responses = FakeResponses()


@pytest.mark.asyncio
async def test_provider_refuses_calls_when_configuration_is_missing() -> None:
    provider = OpenAIResponsesProvider(Settings(_env_file=None))

    with pytest.raises(ProviderNotConfiguredError):
        await provider.generate_text(ProviderRequest(input_text="规划一天行程"))


@pytest.mark.asyncio
async def test_provider_uses_responses_api_without_real_network_call() -> None:
    settings = Settings(
        _env_file=None,
        openai_api_key=SecretStr("test-secret"),
        openai_model="test-model",
    )
    client = FakeClient()
    provider = OpenAIResponsesProvider(settings, client=client)

    result = await provider.generate_text(ProviderRequest(
        input_text="规划一天行程",
        instructions="只返回简短文本",
    ))

    assert client.responses.calls == [{
        "model": "test-model",
        "instructions": "只返回简短文本",
        "input": "规划一天行程",
        "store": False,
    }]
    assert result.response_id == "resp_test_123"
    assert result.request_id == "req_test_456"
    assert result.output_text == "这是测试回答"
    assert "test-secret" not in result.model_dump_json()


@pytest.mark.asyncio
async def test_provider_uses_responses_parse_for_structured_itinerary() -> None:
    settings = Settings(_env_file=None, openai_api_key=SecretStr("test-secret"), openai_model="test-model")
    client = FakeClient()
    provider = OpenAIResponsesProvider(settings, client=client)
    result = await provider.generate_itinerary(ItineraryGenerationRequest(
        user_request="生成完整行程", city="成都", day_count=1, budget_minor=100_000,
        currency="CNY", pace="BALANCED", traveler_count=1,
    ))
    assert result.days[0].items[0].place_query == "武侯祠"
    call = client.responses.parse_calls[0]
    assert call["model"] == "test-model"
    assert call["text_format"] is GeneratedItinerary
    assert call["store"] is False


@pytest.mark.asyncio
async def test_provider_uses_strict_structured_cross_day_output() -> None:
    settings = Settings(_env_file=None, openai_api_key=SecretStr("test-secret"), openai_model="test-model")
    client = FakeClient()
    provider = OpenAIResponsesProvider(settings, client=client)
    result = await provider.generate_cross_day_adjustment(CrossDayAdjustmentRequest(
        user_request="跨日调整", city="成都", day_numbers=[1, 2],
        items=[ExistingItineraryItem(item_id="00000000-0000-4000-8000-000000000020",
              day_number=1, name="武侯祠", start_time="09:00", duration_minutes=90, locked=False)],
    ))
    assert result.moves[0].target_day_number == 2
    call = client.responses.parse_calls[0]
    assert call["text_format"] is GeneratedCrossDayAdjustment
    assert call["store"] is False


@pytest.mark.asyncio
async def test_provider_uses_strict_structured_budget_replan_output() -> None:
    settings = Settings(_env_file=None, openai_api_key=SecretStr("test-secret"), openai_model="test-model")
    client = FakeClient()
    provider = OpenAIResponsesProvider(settings, client=client)
    result = await provider.generate_budget_replan(BudgetReplanRequest(
        user_request="预算控制在 205 元", target_budget_minor=20_500, currency="CNY",
        current_activity_minor=60_000, current_transport_minor=0,
        items=[BudgetReplanItem(item_id="00000000-0000-4000-8000-000000000020", day_number=1,
              name="可选体验", category="ATTRACTION", priority="WANT_TO_GO", cost_minor=40_000, locked=False)],
    ))
    assert result.removals[0].reason == "费用较高"
    call = client.responses.parse_calls[0]
    assert call["text_format"] is GeneratedBudgetReplan
    assert call["store"] is False
