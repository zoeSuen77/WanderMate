from typing import Any
from uuid import UUID

import httpx

from app.config import Settings
from app.schemas import GeoPoint


class SpringToolError(RuntimeError):
    def __init__(self, message: str, *, status_code: int | None = None, retryable: bool = False) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.retryable = retryable


class SpringToolClient:
    def __init__(self, settings: Settings, client: httpx.AsyncClient | None = None) -> None:
        self._settings = settings
        self._owns_client = client is None
        self._client = client or httpx.AsyncClient(
            base_url=settings.spring_base_url.rstrip("/"),
            timeout=settings.spring_timeout_seconds,
            trust_env=False,
        )

    async def close(self) -> None:
        if self._owns_client:
            await self._client.aclose()

    async def get_trip_context(self, trip_id: UUID) -> dict[str, Any]:
        return await self._request("GET", f"/internal/v1/agent/trips/{trip_id}/context")

    async def summarize_budget(self, trip_id: UUID) -> dict[str, Any]:
        return await self._request("GET", f"/internal/v1/agent/trips/{trip_id}/budget")

    async def check_constraints(self, trip_id: UUID) -> dict[str, Any]:
        return await self._request("POST", "/internal/v1/agent/constraints/check", json={"tripId": str(trip_id)})

    async def search_knowledge(self, trip_id: UUID, query: str, limit: int = 5) -> dict[str, Any]:
        return await self._request(
            "POST", "/internal/v1/agent/knowledge/search",
            json={"tripId": str(trip_id), "query": query, "limit": limit},
        )

    async def search_places(
        self,
        *,
        city: str,
        keyword: str,
        category: str | None = None,
    ) -> list[dict[str, Any]]:
        body: dict[str, Any] = {"city": city, "keyword": keyword}
        if category:
            body["category"] = category
        return await self._request("POST", "/internal/v1/agent/places/search", json=body)

    async def calculate_route(
        self,
        *,
        origin: GeoPoint,
        destination: GeoPoint,
        mode: str,
        city: str | None,
    ) -> dict[str, Any]:
        return await self._request(
            "POST",
            "/internal/v1/agent/routes/calculate",
            json={
                "origin": origin.model_dump(),
                "destination": destination.model_dump(),
                "mode": mode,
                "city": city,
            },
        )

    async def create_simple_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]:
        return await self._request(
            "POST", f"/internal/v1/agent/trips/{trip_id}/proposals", json=payload
        )

    async def create_full_itinerary_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]:
        return await self._request(
            "POST", f"/internal/v1/agent/trips/{trip_id}/full-itinerary-proposals", json=payload
        )

    async def create_cross_day_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]:
        return await self._request(
            "POST", f"/internal/v1/agent/trips/{trip_id}/cross-day-proposals", json=payload
        )

    async def create_budget_replan_proposal(self, trip_id: UUID, payload: dict[str, Any]) -> dict[str, Any]:
        return await self._request(
            "POST", f"/internal/v1/agent/trips/{trip_id}/budget-replan-proposals", json=payload
        )

    async def _request(self, method: str, path: str, **kwargs: Any) -> Any:
        token = self._settings.wandermate_agent_internal_token
        if token is None or not token.get_secret_value().strip():
            raise SpringToolError("Spring 内部工具令牌未配置")
        try:
            response = await self._client.request(
                method,
                path,
                headers={"X-WanderMate-Agent-Token": token.get_secret_value()},
                **kwargs,
            )
        except httpx.RequestError as exc:
            raise SpringToolError("Spring 业务工具暂时无法连接", retryable=True) from exc
        if response.is_error:
            try:
                payload = response.json()
                message = payload.get("error", {}).get("message") or "Spring 业务工具调用失败"
            except ValueError:
                message = "Spring 业务工具调用失败"
            raise SpringToolError(
                message,
                status_code=response.status_code,
                retryable=response.status_code >= 500,
            )
        payload = response.json()
        if "data" not in payload:
            raise SpringToolError("Spring 业务工具响应格式无效")
        return payload["data"]
