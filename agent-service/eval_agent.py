"""Live opt-in check through the Java SSE gateway. May incur API charges."""
import json
from time import monotonic
from uuid import uuid4

import httpx

from app.config import BACKEND_URL


def ask(client: httpx.Client, session: str, message: str) -> tuple[list[dict], list[dict]]:
    start = monotonic()
    steps, books, answer = [], [], []
    done = 0
    payload = {"message": message, "session_id": session, "provider": "westlake"}
    with client.stream("POST", "/api/v2/agent/chat", json=payload) as response:
        response.raise_for_status()
        for line in response.iter_lines():
            if not line.startswith("data:"):
                continue
            event = json.loads(line[5:])
            kind, data = event["type"], event.get("content")
            if kind == "error":
                raise RuntimeError(data)
            if kind == "done":
                done += 1
            elif kind == "tool_end":
                steps.append(data)
            elif kind == "route":
                books.append(data)
            elif kind == "token":
                answer.append(data)
    summary = "".join(answer)
    print(f"{message}   {monotonic()-start:.1f}s", [s["name"] for s in steps])
    print(summary)
    assert done == 1 and summary.strip() and "总结中断" not in summary and "调用上限" not in summary
    return steps, books


def main():
    session = uuid4().hex
    with httpx.Client(base_url=BACKEND_URL, timeout=125, trust_env=False) as client:
        trials, books = ask(client, session, "比较上海和南宁的小狗环线，选最接近18公里的")
        routes = [s["route"] for s in trials if s["name"] == "plan_pattern" and s["ok"]]
        assert all(any(city in r["title"] for r in routes) for city in ("上海", "南宁"))
        winner = min(routes, key=lambda r: abs(r["distanceMeters"] - 18000))
        assert len(books) == 1 and all(books[0][k] == v for k, v in winner.items())
        assert books[0]["art"]["targetKm"] == 18 and books[0]["art"]["name"] == "小狗"

        _, books = ask(client, session, "只换成杭州试试，其余条件不变")
        assert len(books) == 1 and "杭州" in books[0]["title"]
        assert books[0]["art"]["targetKm"] == 18 and books[0]["art"]["name"] == "小狗"

        steps, books = ask(client, session, "查一下产品指南，图案骑行可以指定起点吗？")
        assert not books
        assert any("指定起点" in source["title"] for s in steps for source in s["sources"])
    print("三轮检查通过")


if __name__ == "__main__":
    main()
