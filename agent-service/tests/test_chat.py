import json
from unittest import IsolatedAsyncioTestCase
from unittest.mock import AsyncMock, patch

from app import chat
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
        tool = AsyncMock(return_value=("5 公里", {"title": "路书"}))
        with patch.object(chat, "stream", stream), patch.object(chat, "call_tool", tool):
            events = [json.loads(line[6:]) async for line in _event_stream(request)]
        self.assertEqual([e["type"] for e in events],
                         ["meta", "tool_start", "tool_end", "route", "token", "token", "done"])
        self.assertEqual(events[3]["content"]["title"], "路书")
        tool.assert_awaited_once_with("plan_roadbook", {"stops": ["断桥", "雷峰塔"]}, "westlake")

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
