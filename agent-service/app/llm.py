import json
from collections.abc import AsyncIterator
from uuid import uuid4

import httpx

from . import config


async def stream(messages: list[dict], tools: list[dict]) -> AsyncIterator[dict]:
    """OpenAI-compatible SSE. Tool arguments may be split across arbitrary deltas."""
    payload = {"model": config.OLLAMA_MODEL, "messages": messages, "tools": tools,
               "temperature": 0.3, "stream": True}
    calls: dict[int, dict] = {}
    async with httpx.AsyncClient(timeout=httpx.Timeout(115, connect=3)) as client:
        async with client.stream("POST", config.OLLAMA_BASE.rstrip("/") + "/v1/chat/completions",
                                 json=payload) as resp:
            resp.raise_for_status()
            async for line in resp.aiter_lines():
                if not line.startswith("data:"):
                    continue
                data = line[5:].strip()
                if data == "[DONE]":
                    break
                choices = json.loads(data).get("choices") or []
                if not choices:
                    continue
                delta = choices[0].get("delta") or {}
                if delta.get("content"):
                    yield {"type": "token", "content": delta["content"]}
                for part in delta.get("tool_calls") or []:
                    call = calls.setdefault(part.get("index", 0), {
                        "type": "function", "id": "call_" + uuid4().hex,
                        "function": {"name": "", "arguments": ""},
                    })
                    if part.get("id"):
                        call["id"] = part["id"]
                    fn = part.get("function") or {}
                    call["function"]["name"] += fn.get("name") or ""
                    call["function"]["arguments"] += fn.get("arguments") or ""
    if calls:
        yield {"type": "calls", "content": list(calls.values())}


async def ping() -> bool:
    try:
        async with httpx.AsyncClient(timeout=2) as client:
            resp = await client.get(config.OLLAMA_BASE.rstrip("/") + "/v1/models")
            return resp.is_success and any(
                item.get("id") == config.OLLAMA_MODEL for item in resp.json().get("data", [])
            )
    except (httpx.HTTPError, ValueError):
        return False
