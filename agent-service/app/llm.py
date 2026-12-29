import json
from collections.abc import AsyncIterator
from uuid import uuid4

import httpx

from . import config


async def stream(messages: list[dict], tools: list[dict]) -> AsyncIterator[dict]:
    """OpenAI-compatible SSE. Tool arguments may be split across arbitrary deltas."""
    payload = {"model": config.MODEL, "messages": messages, "tools": tools,
               "temperature": 0.3, "stream": True}
    if config.ENGINE == "deepseek":
        payload.update(thinking={"type": "disabled"}, max_tokens=1200)
    calls: dict[int, dict] = {}
    complete = False
    # Retry connection establishment only. Never replay an already streamed generation.
    transport = None if config.TRUST_PROXY else httpx.AsyncHTTPTransport(retries=1)
    async with httpx.AsyncClient(trust_env=config.TRUST_PROXY, transport=transport,
                                 timeout=httpx.Timeout(30, connect=6)) as client:
        async with client.stream("POST", config.BASE + "/chat/completions", headers=config.headers(),
                                 json=payload) as resp:
            resp.raise_for_status()
            async for line in resp.aiter_lines():
                if not line.startswith("data:"):
                    continue
                data = line[5:].strip()
                if data == "[DONE]":
                    complete = True
                    break
                frame = json.loads(data)
                if frame.get("error"):
                    raise ValueError("model error")
                choices = frame.get("choices") or []
                if not choices:
                    continue
                if choices[0].get("finish_reason") in {"length", "content_filter"}:
                    raise ValueError("incomplete generation")
                if choices[0].get("finish_reason") in {"stop", "tool_calls"}:
                    complete = True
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
    if not complete:
        raise ValueError("interrupted stream")
    if calls:
        yield {"type": "calls", "content": list(calls.values())}


async def ping() -> bool:
    try:
        async with httpx.AsyncClient(trust_env=config.TRUST_PROXY, timeout=6) as client:
            resp = await client.get(config.BASE + "/models", headers=config.headers())
            return resp.is_success and any(
                item.get("id") == config.MODEL for item in resp.json().get("data", [])
            )
    except (httpx.HTTPError, ValueError, KeyError):
        return False
