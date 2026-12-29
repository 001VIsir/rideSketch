import os

BACKEND_URL = os.getenv("BACKEND_URL", "http://127.0.0.1:8080")
ENGINE = os.getenv("AGENT_MODEL_PROVIDER", "ollama").lower()
if ENGINE not in {"ollama", "deepseek"}:
    raise ValueError("AGENT_MODEL_PROVIDER must be ollama or deepseek")

# Never send a cloud credential to a configurable Ollama endpoint.
if ENGINE == "deepseek":
    BASE = "https://api.deepseek.com"
    MODEL = os.getenv("DEEPSEEK_MODEL") or "deepseek-flash"
else:
    BASE = os.getenv("OLLAMA_BASE", "http://127.0.0.1:11434").rstrip("/") + "/v1"
    MODEL = os.getenv("OLLAMA_MODEL", "qwen3:8b")


def headers() -> dict[str, str]:
    if ENGINE != "deepseek":
        return {}
    return {"Authorization": "Bearer " + os.environ["DEEPSEEK_API_KEY"]}


TRUST_PROXY = ENGINE == "deepseek" and os.getenv("AGENT_TRUST_PROXY") == "1"
MAX_TOOL_ROUNDS = max(1, min(6, int(os.getenv("MAX_TOOL_ROUNDS", "4"))))
MAX_CALLS = 8
TURN_TIMEOUT = 110
