from uuid import UUID

import httpx
import pytest
from pydantic import SecretStr

from app.config import Settings
from app.tools.spring_client import SpringToolClient, SpringToolError


@pytest.mark.asyncio
async def test_client_sends_service_token_and_unwraps_data() -> None:
    seen_headers: dict[str, str] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen_headers.update(request.headers)
        return httpx.Response(200, json={"data": {"tripId": "00000000-0000-4000-8000-000000000099"}})

    transport = httpx.MockTransport(handler)
    async with httpx.AsyncClient(transport=transport, base_url="http://spring.test") as http_client:
        client = SpringToolClient(
            Settings(
                _env_file=None,
                spring_base_url="http://spring.test",
                wandermate_agent_internal_token=SecretStr("test-agent-token"),
            ),
            client=http_client,
        )
        result = await client.summarize_budget(UUID("00000000-0000-4000-8000-000000000099"))

    assert result["tripId"].endswith("99")
    assert seen_headers["x-wandermate-agent-token"] == "test-agent-token"


@pytest.mark.asyncio
async def test_client_refuses_calls_without_internal_token() -> None:
    client = SpringToolClient(Settings(_env_file=None))

    with pytest.raises(SpringToolError, match="令牌未配置"):
        await client.get_trip_context(UUID("00000000-0000-4000-8000-000000000099"))

    await client.close()


@pytest.mark.asyncio
async def test_client_searches_knowledge_through_internal_boundary() -> None:
    seen: dict[str, object] = {}

    def handler(request: httpx.Request) -> httpx.Response:
        seen["path"] = request.url.path
        seen["body"] = request.read().decode()
        return httpx.Response(200, json={"data": {"source": "RAG", "snippets": []}})

    transport = httpx.MockTransport(handler)
    async with httpx.AsyncClient(transport=transport, base_url="http://spring.test") as http_client:
        client = SpringToolClient(Settings(
            _env_file=None, spring_base_url="http://spring.test",
            wandermate_agent_internal_token=SecretStr("test-agent-token"),
        ), client=http_client)
        result = await client.search_knowledge(
            UUID("00000000-0000-4000-8000-000000000099"), "磁器口", 3)

    assert result["source"] == "RAG"
    assert seen["path"] == "/internal/v1/agent/knowledge/search"
    assert '"limit":3' in str(seen["body"])
