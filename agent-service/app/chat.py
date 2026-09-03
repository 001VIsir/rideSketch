import json
from collections import OrderedDict
from collections.abc import AsyncIterator
from typing import Any

from . import config
from .llm import stream
from .tools import TOOLS, call_tool

SYSTEM_PROMPT = """你是骑迹的中文骑行助手。需要路线时必须调用 plan_roadbook 工具，按顺序提供地名。
使用工具返回的实际里程和耗时，规划失败时说明原因，不要编造路线、坡度、天气或通行信息。
如有歧义先确认地点。回答简短，使用纯文本。"""
LOCAL = """当前使用杭州西湖离线路网。可选湖滨公园、断桥残雪、曲院风荷、花港观鱼、雷峰塔、
柳浪闻莺、岳王庙、龙井村、灵隐寺、茅家埠、满觉陇、太子湾公园、杭州动物园、六和塔、九溪烟树、
武林广场、龙翔桥、黄龙体育中心、浙江大学玉泉校区、杭州植物园、孤山、白堤、苏堤、杨公堤、
长桥公园、杭州少年宫、涌金门、黄龙洞、杭州站、一公园。环西湖可按前五个地点依次经过后回到湖滨公园。"""

history: OrderedDict[tuple, list[dict]] = OrderedDict()


async def run(session_id: str, user_message: str, user_info: dict[str, Any] | None = None,
              provider: str = "westlake") -> AsyncIterator[dict]:
    key = ((user_info or {}).get("id"), session_id, provider)
    yield {"type": "meta", "content": {"session_id": session_id, "model": config.OLLAMA_MODEL}}
    local = provider == "westlake"
    prompt = SYSTEM_PROMPT + (LOCAL if local else "使用天地图地名查询，请尽量补全城市名。")
    question = {"role": "user", "content": user_message}
    messages = [{"role": "system", "content": prompt}, *history.get(key, []), question]
    tools = TOOLS[:1] if local else TOOLS
    last_route = ""
    for _ in range(config.MAX_TOOL_ROUNDS):
        answer, calls = "", []
        async for event in stream(messages, tools):
            if event["type"] == "token":
                answer += event["content"]
                yield event
            else:
                calls = event["content"]
        if not calls:
            if not answer:
                answer = last_route or "未获得回复，请补充起点、途经点和终点。"
                yield {"type": "token", "content": answer}
            history[key] = [*history.get(key, []), question, {"role": "assistant", "content": answer}][-12:]
            history.move_to_end(key)
            if len(history) > 256:
                history.popitem(last=False)
            return
        if len(calls) > 5:
            raise ValueError("too many tool calls")
        messages.append({"role": "assistant", "content": answer or None, "tool_calls": calls})
        for call in calls:
            fn = call["function"]
            args = json.loads(fn["arguments"] or "{}")
            yield {"type": "tool_start", "content": {"name": fn["name"]}}
            result, book = await call_tool(fn["name"], args, provider)
            yield {"type": "tool_end", "content": {"name": fn["name"], "result": result}}
            if book:
                last_route = result
                yield {"type": "route", "content": book}
            messages.append({"role": "tool", "tool_call_id": call["id"], "content": result})
    yield {"type": "token", "content": last_route or "没有找到可用路线，请调整地点后重试。"}
