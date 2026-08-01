import pytest
from httpx import ASGITransport, AsyncClient
from pydantic import SecretStr

from app.config import Settings
from app.main import create_app


async def get_health(settings: Settings):
    transport = ASGITransport(app=create_app(settings))
    async with AsyncClient(transport=transport, base_url="http://agent.test") as client:
        return await client.get("/health")


@pytest.mark.asyncio
async def test_health_stays_available_without_optional_credentials() -> None:
    settings = Settings(_env_file=None)
    response = await get_health(settings)

    assert response.status_code == 200
    payload = response.json()
    assert payload["status"] == "ok"
    assert payload["openai"]["configured"] is False
    assert payload["spring_tools"]["configured"] is False
    assert "OPENAI_API_KEY" in payload["openai"]["detail"]


@pytest.mark.asyncio
async def test_health_reports_configuration_without_exposing_secrets() -> None:
    settings = Settings(
        _env_file=None,
        openai_api_key=SecretStr("test-openai-secret"),
        openai_model="test-model",
        wandermate_agent_internal_token=SecretStr("test-spring-secret"),
    )
    response = await get_health(settings)

    assert response.status_code == 200
    body = response.text
    assert response.json()["openai"]["configured"] is True
    assert response.json()["spring_tools"]["configured"] is True
    assert "test-openai-secret" not in body
    assert "test-spring-secret" not in body
