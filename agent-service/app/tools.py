"""Read-only capabilities. Business data comes exclusively from the Java APIs."""
from dataclasses import dataclass, field
from typing import Annotated, Literal

import httpx
from langchain_core.utils.function_calling import convert_to_openai_tool
from pydantic import BaseModel, ConfigDict, Field, StringConstraints

from . import config

Text = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=100)]


class Arguments(BaseModel):
    model_config = ConfigDict(extra="forbid", strict=True, allow_inf_nan=False)


class PlanRoadbook(Arguments):
    """按顺序提供普通路线的地名，环线须在末尾重复起点。图案骑行请用 plan_pattern。"""
    stops: list[Text] = Field(min_length=2, max_length=10)
    mode: Literal["riding", "walking"] = "riding"


class PlanPattern(Arguments):
    """按城市试算一条图案骑行环线。比较多城须每城调用一次，保持相同图案和目标里程。"""
    city: Literal["北京", "上海", "南宁", "杭州"]
    pattern: Literal["dog", "heart", "circle", "rabbit", "star"] = Field(
        description="小狗 dog，爱心 heart，圆形 circle，兔子 rabbit，五角星 star")
    distance_km: float = Field(ge=5, le=36, description="目标公里数，未指定时默认 18")
    rotate_deg: float = Field(default=0, ge=-180, le=180, description="仅在用户指定或匹配失败时调整")


class Geocode(Arguments):
    """通过天地图查询地名及经纬度。"""
    address: Text
    city: Text | None = None


class SearchGuide(Arguments):
    """检索产品指南，查询支持城市、起点、里程、通行、模板、地图或导出规则。"""
    query: Text = Field(description="简短的中文关键词，如 图案里程限制、指定起点、导出 GPX")


FUNCTIONS = {"plan_roadbook": PlanRoadbook, "plan_pattern": PlanPattern,
             "search_guide": SearchGuide, "geocode_address": Geocode}


def available(provider: str) -> dict[str, type[Arguments]]:
    return {name: cls for name, cls in FUNCTIONS.items()
            if name != "geocode_address" or provider == "tianditu"}


def schemas(provider: str) -> list[dict]:
    tools = []
    for name, cls in available(provider).items():
        tool = convert_to_openai_tool(cls)
        tool["function"]["name"] = name
        tools.append(tool)
    return tools


@dataclass
class Observation:
    text: str
    book: dict | None = None
    sources: list[dict] = field(default_factory=list)
    ok: bool = True


def roadbook(book: dict) -> Observation:
    text = (f"{book['title']}，{book['distanceMeters']} 米，"
            f"预计 {max(1, round(book['durationSeconds']/60))} 分钟")
    if book.get("art"):
        target = book["art"]["targetKm"]
        delta = abs(book["distanceMeters"] - target * 1000)
        text += f"，目标 {target:g} 公里，相差 {delta:g} 米，起点 {book['stops'][0]['name']}"
    else:
        text += "，" + " → ".join(p["name"] for p in book["stops"])
    if book.get("ascentMeters") is not None:
        text += f"，爬升约 {book['ascentMeters']} 米"
    return Observation(text, book)


async def call_tool(args: Arguments, provider: str) -> Observation:
    try:
        async with httpx.AsyncClient(base_url=config.BACKEND_URL, timeout=45, trust_env=False) as client:
            if isinstance(args, PlanPattern):
                resp = await client.post("/api/v2/routes/pattern/ride", json={
                    "city": args.city, "pattern": args.pattern,
                    "distanceKm": args.distance_km, "rotateDeg": args.rotate_deg})
            elif isinstance(args, PlanRoadbook):
                resp = await client.post("/api/v2/roadbooks/plan", json={
                    **args.model_dump(), "provider": provider})
            elif isinstance(args, SearchGuide):
                resp = await client.get("/api/v2/roadbooks/guide", params={"q": args.query})
            elif isinstance(args, Geocode) and provider == "tianditu":
                resp = await client.get("/api/v2/map/geocode", params=args.model_dump(exclude_none=True))
            else:
                return Observation("当前地图模式未开放该工具。", ok=False)
            resp.raise_for_status()
            result = resp.json()
            if not result.get("success"):
                return Observation(result.get("message") or "规划失败，请核对参数。", ok=False)
            data = result["data"]
            if isinstance(args, SearchGuide):
                if not data:
                    return Observation("指南无匹配条目，请说明未查到依据。", ok=False)
                return Observation("\n".join(f"《{s['title']}》{s['text']}" for s in data), sources=data)
            if isinstance(args, Geocode):
                if not data:
                    return Observation("未找到该地点，请确认城市和名称。", ok=False)
                return Observation(f"{data[0]['formattedAddress']} {data[0]['location']}")
            return roadbook(data)
    except (httpx.HTTPError, KeyError, TypeError, IndexError, ValueError):
        return Observation("规划服务调用失败，请检查地点和服务状态。", ok=False)
