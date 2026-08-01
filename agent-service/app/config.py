from functools import lru_cache
from pathlib import Path

from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=".env",
        env_file_encoding="utf-8",
        extra="ignore",
        case_sensitive=False,
    )

    service_name: str = "wandermate-agent-service"
    service_environment: str = "local"
    agent_host: str = "127.0.0.1"
    agent_port: int = Field(default=8090, ge=1, le=65535)
    agent_log_level: str = "info"

    openai_api_key: SecretStr | None = None
    openai_model: str | None = None
    openai_timeout_seconds: float = Field(default=30.0, gt=0, le=120)
    openai_max_retries: int = Field(default=2, ge=0, le=5)

    spring_base_url: str = "http://127.0.0.1:8080"
    spring_timeout_seconds: float = Field(default=10.0, gt=0, le=60)
    wandermate_agent_internal_token: SecretStr | None = None

    complex_planning_enabled: bool = False
    langgraph_checkpoint_path: Path = Path("data/langgraph-checkpoints.sqlite3")

    @property
    def openai_configured(self) -> bool:
        return self._has_secret(self.openai_api_key) and bool(self.openai_model and self.openai_model.strip())

    @property
    def spring_tools_configured(self) -> bool:
        return self._has_secret(self.wandermate_agent_internal_token)

    @staticmethod
    def _has_secret(value: SecretStr | None) -> bool:
        return bool(value and value.get_secret_value().strip())


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()
