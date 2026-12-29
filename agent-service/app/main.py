import json
from uuid import uuid4
from typing import Literal
from typing import Any, AsyncGenerator

from fastapi import FastAPI, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

from . import config
from .chat import run
from .llm import ping

app = FastAPI(title="rideSketch agent-service", version="0.3.0")

app.add_middleware(
    CORSMiddleware,
    allow_origins=["http://localhost:5173", "http://127.0.0.1:5173"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


class ChatRequest(BaseModel):
    message: str = Field(min_length=1, max_length=1000)
    session_id: str = Field(default_factory=lambda: uuid4().hex, min_length=1, max_length=100)
    provider: Literal["westlake", "tianditu"] = "westlake"
    user: dict[str, Any] | None = None


async def _event_stream(req: ChatRequest) -> AsyncGenerator[str, None]:
    try:
        async for event in run(req.session_id, req.message, req.user, req.provider):
            yield f"data: {json.dumps(event, ensure_ascii=False)}\n\n"
    except TimeoutError:
        error = {"type": "error", "content": "规划超时，请减少比较城市或稍后重试。"}
        yield f"data: {json.dumps(error, ensure_ascii=False)}\n\n"
    except Exception:
        error = {"type": "error", "content": "模型未就绪或回复格式异常，请检查 Agent 配置或切换至快捷规划。"}
        yield f"data: {json.dumps(error, ensure_ascii=False)}\n\n"
    yield 'data: {"type":"done"}\n\n'


@app.get("/health")
async def health() -> dict[str, Any]:
    llm_ok = await ping()
    return {
        "status": "ok",
        "service": "agent-service",
        "llm_available": llm_ok,
        "model": config.MODEL,
        "provider": config.ENGINE,
    }


@app.post("/chat/stream")
async def chat_stream(req: ChatRequest) -> StreamingResponse:
    if not req.message.strip():
        raise HTTPException(status_code=400, detail="消息不能为空")
    return StreamingResponse(
        _event_stream(req),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )
