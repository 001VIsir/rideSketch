import json
from unittest import IsolatedAsyncioTestCase
from unittest.mock import patch

import httpx

from app import config, llm
from app.tools import call_tool, PlanPattern, SearchGuide


class TransportTests(IsolatedAsyncioTestCase):
    async def test_tool_fragments_reassemble_by_index_and_ignore_reasoning(self):
        def response(req):
            self.assertNotIn("authorization", req.headers)
            deltas = [{"reasoning_content": "hidden", "tool_calls": [
                {"index": 0, "id": "abc", "function": {"name": "plan_", "arguments": '{"ci'}},
                {"index": 1, "id": "def", "function": {"name": "search_guide", "arguments": "{}"}}]},
                {"tool_calls": [{"index": 0, "function": {"name": "pattern", "arguments": 'ty":"上海"}'}}]}]
            text = "".join("data: " + json.dumps({"choices": [{"delta": d}]}) + "\n\n" for d in deltas)
            return httpx.Response(200, text=text + "data: [DONE]\n\n")
        transport = httpx.MockTransport(response)
        with patch.object(config, "ENGINE", "ollama"), patch.object(config, "TRUST_PROXY", False), \
                patch.object(llm.httpx, "AsyncHTTPTransport", return_value=transport):
            events = [e async for e in llm.stream([], [])]
        self.assertEqual(len(events), 1)
        calls = events[0]["content"]
        self.assertEqual([c["id"] for c in calls], ["abc", "def"])
        self.assertEqual(calls[0]["function"], {"name": "plan_pattern", "arguments": '{"city":"上海"}'})

    async def test_maps_validated_arguments_to_java_and_preserves_guide_sources(self):
        def response(req):
            self.assertNotIn("authorization", req.headers)
            if req.url.path.endswith("guide"):
                self.assertEqual(req.url.params["q"], "导出")
                return httpx.Response(200, json={"success": True, "data": [{"title": "导出", "text": "GPX"}]})
            self.assertEqual(req.url.path, "/api/v2/routes/pattern/ride")
            self.assertEqual(json.loads(req.content), {"city": "北京", "pattern": "dog",
                                                       "distanceKm": 18, "rotateDeg": 0})
            return httpx.Response(200, json={"success": False, "message": "请调整角度"})

        real_client = httpx.AsyncClient
        with patch("app.tools.httpx.AsyncClient", side_effect=lambda **kw:
                   real_client(**kw, transport=httpx.MockTransport(response))):
            guide = await call_tool(SearchGuide(query="导出"), "westlake")
            result = await call_tool(PlanPattern(city="北京", pattern="dog", distance_km=18), "westlake")
        self.assertEqual(guide.sources[0]["title"], "导出")
        self.assertIn("GPX", guide.text)
        self.assertFalse(result.ok)
        self.assertEqual(result.text, "请调整角度")
