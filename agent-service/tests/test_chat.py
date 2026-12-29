import json
import asyncio
from unittest import IsolatedAsyncioTestCase
from unittest.mock import AsyncMock, patch

from app import chat, config
from app.tools import Observation, PlanRoadbook, PlanPattern, roadbook
from app.main import ChatRequest, _event_stream


class ChatTests(IsolatedAsyncioTestCase):
    def setUp(self):
        chat.history.clear()

    async def test_route_and_stream_with_tool_round(self):
        async def stream(messages, tools):
            if messages[-1]["role"] == "tool":
                self.assertEqual(messages[-1]["tool_call_id"], "call-1")
                yield {"type": "token", "content": "骑行"}
                yield {"type": "token", "content": "路线"}
            else:
                yield {"type": "calls", "content": [{
                    "id": "call-1", "type": "function",
                    "function": {"name": "plan_roadbook", "arguments": '{"stops":["断桥","雷峰塔"]}'},
                }]}

        request = ChatRequest(message="规划骑行路线", provider="westlake")
        tool = AsyncMock(return_value=Observation("5 公里", {"title": "路书", "distanceMeters": 5000}))
        with patch.object(chat, "stream", stream), patch.object(chat, "call_tool", tool):
            events = [json.loads(line[6:]) async for line in _event_stream(request)]
        self.assertEqual([e["type"] for e in events],
                         ["meta", "tool_start", "tool_end", "token", "token", "route", "done"])
        self.assertEqual(events[5]["content"]["title"], "路书")
        tool.assert_awaited_once_with(PlanRoadbook(stops=["断桥", "雷峰塔"]), "westlake")

    async def test_user_and_provider_isolate_history(self):
        lengths = []

        async def stream(messages, tools):
            lengths.append(len(messages))
            yield {"type": "token", "content": "ok"}

        with patch.object(chat, "stream", stream):
            for uid, provider in [(1, "westlake"), (1, "westlake"), (2, "westlake"), (1, "tianditu")]:
                _ = [e async for e in chat.run("demo", "hello", {"id": uid}, provider)]
        self.assertEqual(lengths, [2, 4, 2, 2])

    async def test_model_error_is_sanitized_and_ends_once(self):
        async def broken(*args):
            raise ValueError("private diagnostic")
            yield

        with patch.object(chat, "stream", broken):
            events = [json.loads(line[6:]) async for line in _event_stream(ChatRequest(message="hello"))]
        self.assertEqual([e["type"] for e in events], ["meta", "error", "done"])
        self.assertNotIn("private diagnostic", events[1]["content"])

    @staticmethod
    def call(name, args, number=1):
        return {"id": f"call-{number}", "type": "function",
                "function": {"name": name, "arguments": json.dumps(args, ensure_ascii=False)}}

    @staticmethod
    def pattern(city, meters):
        return roadbook({"title": city + "小狗", "distanceMeters": meters, "durationSeconds": 3600,
                         "stops": [{"name": "路口"}], "art": {"targetKm": 18, "name": "小狗"},
                         "path": [[121, 31], [121.1, 31]]})

    async def test_compares_two_cities_emits_one_route_and_keeps_only_summary(self):
        async def model(messages, tools):
            self.assertNotIn("path", str(messages))
            if messages[-1]["role"] == "tool":
                self.assertIn("待上图路线：上海小狗", messages[-1]["content"])
                self.assertEqual([m["tool_call_id"] for m in messages[-2:]], ["call-1", "call-2"])
                yield {"type": "token", "content": "已比较"}
            else:
                yield {"type": "calls", "content": [
                    self.call("plan_pattern", dict(city=c, pattern="dog", distance_km=18), i)
                    for i, c in enumerate(["上海", "南宁"], 1)]}

        tool = AsyncMock(side_effect=[self.pattern("上海", 18547), self.pattern("南宁", 16590)])
        with patch.object(chat, "stream", model), patch.object(chat, "call_tool", tool):
            events = [e async for e in chat.run("x", "比较上海与南宁")]
        self.assertEqual([e["content"]["title"] for e in events if e["type"] == "route"], ["上海小狗"])
        self.assertIn("18547", str(chat.history))
        self.assertNotIn("path", str(chat.history))

    async def test_failed_observation_can_be_replanned(self):
        async def model(messages, tools):
            n = sum(m["role"] == "tool" for m in messages)
            if n == 1:
                self.assertIn("没有匹配", messages[-1]["content"])
            if n == 2:
                yield {"type": "token", "content": "成功"}
            else:
                yield {"type": "calls", "content": [self.call("plan_pattern",
                       dict(city="杭州", pattern="dog", distance_km=18, rotate_deg=9 * n), n)]}

        tool = AsyncMock(side_effect=[Observation("没有匹配", ok=False), self.pattern("杭州", 17980)])
        with patch.object(chat, "stream", model), patch.object(chat, "call_tool", tool):
            events = [e async for e in chat.run("x", "失败时换角度再试")]
        self.assertEqual([e["content"]["ok"] for e in events if e["type"] == "tool_end"], [False, True])
        tool.assert_called_with(PlanPattern(city="杭州", pattern="dog", distance_km=18, rotate_deg=9),
                                "westlake")

    async def test_disallowed_malformed_and_out_of_range_calls_do_not_reach_java(self):
        async def model(messages, tools):
            self.assertNotIn("geocode_address", str(tools))
            broken = self.call("plan_pattern", {})
            broken["function"]["arguments"] = "{"
            yield {"type": "calls", "content": [broken, self.call("geocode_address", {"address": "湖滨"}),
                   self.call("plan_pattern", {"city": "杭州", "pattern": "dog", "distance_km": 65}),
                   self.call("search_guide", {"query": "地点", "url": "http://example.org"})]}

        with patch.object(chat, "stream", model), patch.object(chat, "call_tool") as tool:
            events = [e async for e in chat.run("x", "测试")]
        tool.assert_not_called()
        self.assertEqual(len([e for e in events if e["type"] == "tool_end"]), config.MAX_CALLS)
        self.assertFalse(any(e["type"] == "route" for e in events))

    async def test_budget_and_duplicate_suppression(self):
        async def model(messages, tools):
            yield {"type": "calls", "content": [self.call("search_guide", {"query": "GPX"})]}

        source = {"title": "导出", "text": "点击导出"}
        tool = AsyncMock(return_value=Observation("点击导出", sources=[source]))
        with patch.object(chat, "stream", model), patch.object(chat, "call_tool", tool):
            events = [e async for e in chat.run("x", "怎么导出")]
        tool.assert_awaited_once()
        ends = [e["content"] for e in events if e["type"] == "tool_end"]
        self.assertEqual(len(ends), config.MAX_TOOL_ROUNDS)
        self.assertEqual(ends[0]["sources"], [source])
        self.assertFalse(ends[-1]["ok"])
        self.assertIn("上限", events[-1]["content"])

    async def test_preserves_a_computed_route_when_model_summary_breaks(self):
        async def model(messages, tools):
            if messages[-1]["role"] == "tool":
                raise ValueError("internal detail")
            yield {"type": "calls", "content": [self.call("plan_pattern",
                   dict(city="南宁", pattern="dog", distance_km=18))]}

        with patch.object(chat, "stream", model), patch.object(chat, "call_tool",
                                                              return_value=self.pattern("南宁", 16590)):
            events = [e async for e in chat.run("x", "南宁小狗")]
        self.assertNotIn("internal detail", str(events))
        self.assertIn("模型总结中断", str(events))
        self.assertEqual([e["content"]["distanceMeters"] for e in events if e["type"] == "route"], [16590])

    async def test_timeout_releases_session_without_committing_partial_memory(self):
        async def slow(*args):
            await asyncio.sleep(1)
            yield {"type": "token", "content": "不应输出"}

        with patch.object(chat, "stream", slow), patch.object(config, "TURN_TIMEOUT", 0.02):
            events = [json.loads(line[6:]) async for line in _event_stream(ChatRequest(message="慢请求"))]
        self.assertEqual([e["type"] for e in events], ["meta", "error", "done"])
        self.assertIn("超时", events[1]["content"])
        self.assertFalse(chat.history)
        self.assertFalse(chat.active)
