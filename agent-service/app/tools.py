"""Tools remain thin clients. Java owns place resolution, routing and metrics."""
from typing import Any

import httpx

from . import config


def function(name: str, description: str, properties: dict, required: list[str]) -> dict:
    return {"type": "function", "function": {
        "name": name, "description": description,
        "parameters": {"type": "object", "properties": properties, "required": required},
    }}


TOOLS = [
    function("plan_roadbook", "规划真实的骑行或步行路书并在地图显示。提供按顺序排列的地名，环线须在末尾重复起点。", {
        "stops": {"type": "array", "items": {"type": "string"}, "minItems": 2, "maxItems": 10},
        "mode": {"type": "string", "enum": ["riding", "walking"]},
    }, ["stops"]),
    function("geocode_address", "天地图地点查询，获取经度和纬度。", {
        "address": {"type": "string"}, "city": {"type": "string"},
    }, ["address"]),
]


async def call_tool(name: str, args: dict[str, Any], provider: str) -> tuple[str, dict | None]:
    try:
        async with httpx.AsyncClient(base_url=config.BACKEND_URL, timeout=60) as client:
            if name == "geocode_address" and provider == "tianditu":
                resp = await client.get("/api/v2/map/geocode", params={
                    "address": args["address"], "city": args.get("city", ""),
                })
                resp.raise_for_status()
                items = resp.json().get("data")
                if not items:
                    return "未找到该地点，请确认城市和名称。", None
                return f"{items[0]['formattedAddress']} {items[0]['location']}", None
            if name != "plan_roadbook":
                return "当前模式不支持该工具。", None
            resp = await client.post("/api/v2/roadbooks/plan", json={
                "stops": args["stops"], "mode": args.get("mode", "riding"), "provider": provider,
            })
            resp.raise_for_status()
            result = resp.json()
            if not result.get("success"):
                return "规划失败：" + result.get("message", "请检查地点"), None
            book = result["data"]
            stops = " → ".join(p["name"] for p in book["stops"])
            summary = (f"{stops}，约 {book['distanceMeters']/1000:.1f} 公里，"
                       f"预计 {max(1, round(book['durationSeconds']/60))} 分钟。")
            if book.get("ascentMeters") is not None:
                summary += f"累计爬升约 {book['ascentMeters']} 米。"
            return summary, book
    except (httpx.HTTPError, KeyError, TypeError, ValueError):
        return "规划服务调用失败，请检查地点和服务状态。", None
