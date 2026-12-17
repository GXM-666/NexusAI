from __future__ import annotations

import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

import pytest
from fastapi.testclient import TestClient

from app.main import create_app
from nexus_sdk import NexusEventType, decode_sse, validate_event_sequence

PLUGIN_KEY = "test-key"
CTX_HEADERS = {
    "X-Nexus-Plugin-Key": PLUGIN_KEY,
    "X-Nexus-Tenant-Id": "1",
    "X-Nexus-User-Id": "2",
    "X-Nexus-Trace-Id": "trace-kb-1",
    "X-Nexus-Session-Id": "sess-9",
}
RECEIVED: dict[str, str] = {}


class MockShopkeeperHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, format, *args):  # noqa: A002
        return

    def _json(self, status: int, body: dict) -> None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _sse(self, frames: list[tuple[str, dict]]) -> None:
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Connection", "close")
        self.end_headers()
        for name, payload in frames:
            self.wfile.write(
                f"event: {name}\ndata: {json.dumps(payload, ensure_ascii=False)}\n\n".encode("utf-8")
            )
            self.wfile.flush()

    def do_GET(self):  # noqa: N802
        if self.path in ("/doc-types", "/history/health-check"):
            self._json(200, {"ok": True})
            return
        if self.path.startswith("/stream/"):
            task_id = self.path.rsplit("/", 1)[-1]
            if task_id == "task-final-only":
                self._sse(
                    [
                        ("ready", {}),
                        ("progress", {"done_list": [], "running_list": ["retrieve"]}),
                        ("final", {"answer": "最终答案"}),
                    ]
                )
            elif task_id == "task-error":
                self._sse([("ready", {}), ("error", {"message": "检索失败"})])
            else:
                self._sse(
                    [
                        ("ready", {}),
                        ("progress", {"done_list": ["parse"], "running_list": ["retrieve"]}),
                        ("log", {"seq": 1, "event": "start", "node": "retrieve", "node_cn": "检索", "title": "开始"}),
                        ("delta", {"delta": "你好，"}),
                        ("delta", {"delta": "世界"}),
                        ("final", {"answer": "你好，世界"}),
                    ]
                )
            return
        self._json(404, {"message": "not found"})

    def do_POST(self):  # noqa: N802
        length = int(self.headers.get("Content-Length", "0"))
        body = json.loads(self.rfile.read(length).decode("utf-8") or "{}")
        RECEIVED["session_id"] = str(body.get("session_id"))
        RECEIVED["api_key"] = self.headers.get("X-API-Key", "")
        RECEIVED["is_stream"] = str(body.get("is_stream"))
        query = body.get("query", "")
        if query == "submit_error":
            self._json(500, {"message": "boom"})
            return
        if query == "final_only":
            task_id = "task-final-only"
        elif query == "error":
            task_id = "task-error"
        else:
            task_id = "task-normal"
        self._json(200, {"message": "ok", "session_id": body.get("session_id"), "task_id": task_id})


@pytest.fixture(scope="module")
def upstream_url():
    server = ThreadingHTTPServer(("127.0.0.1", 0), MockShopkeeperHandler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    yield f"http://127.0.0.1:{server.server_address[1]}"
    server.shutdown()
    server.server_close()


def _client(url: str, timeout: float = 5.0) -> TestClient:
    return TestClient(create_app(url, url, "sk-test", timeout, PLUGIN_KEY), raise_server_exceptions=False)


def test_translates_two_stage_stream_and_maps_session(upstream_url):
    response = _client(upstream_url).post("/ask", json={"query": "制度是什么"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [e.event for e in events] == [
        NexusEventType.META,
        NexusEventType.PROGRESS,
        NexusEventType.LOG,
        NexusEventType.TEXT,
        NexusEventType.TEXT,
        NexusEventType.DONE,
    ]
    assert events[0].data.sessionId == "1:2:sess-9"
    assert events[0].data.pluginId == "ask-kb"
    assert [s.status for s in events[1].data.steps] == ["success", "running"]
    assert events[2].data.title == "检索·开始"
    assert events[2].data.node == "retrieve"
    assert RECEIVED == {"session_id": "1:2:sess-9", "api_key": "sk-test", "is_stream": "True"}


def test_final_answer_is_emitted_when_no_delta(upstream_url):
    response = _client(upstream_url).post("/ask", json={"query": "final_only"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    texts = [e.data.delta for e in events if e.event is NexusEventType.TEXT]
    assert texts == ["最终答案"]


def test_native_error_event(upstream_url):
    response = _client(upstream_url).post("/ask", json={"query": "error"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert events[-1].event is NexusEventType.ERROR
    assert events[-1].data.code == "PLUGIN_ERROR"
    assert "检索失败" in events[-1].data.message


def test_submit_http_error_maps_to_plugin_error(upstream_url):
    response = _client(upstream_url).post("/ask", json={"query": "submit_error"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert events[-1].event is NexusEventType.ERROR
    assert events[-1].data.code == "PLUGIN_ERROR"


def test_upstream_down_maps_to_plugin_unavailable():
    response = _client("http://127.0.0.1:1", 1.0).post("/ask", json={"query": "q"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert events[-1].event is NexusEventType.ERROR
    assert events[-1].data.code == "PLUGIN_UNAVAILABLE"


def test_health_probes_import_and_query(upstream_url):
    assert _client(upstream_url).get("/health").json()["status"] == "UP"
    down = TestClient(create_app("http://127.0.0.1:1", "http://127.0.0.1:1", "", 1.0, PLUGIN_KEY))
    response = down.get("/health")
    assert response.status_code == 503
    body = response.json()
    assert body["status"] == "DOWN"
    assert body["dependencies"] == {"import": "DOWN", "query": "DOWN"}