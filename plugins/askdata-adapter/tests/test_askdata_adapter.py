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
    "X-Nexus-Trace-Id": "trace-data-1",
    "X-Nexus-Session-Id": "sess-1",
}


class MockDataAgentHandler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, format, *args):  # noqa: A002
        return

    def _send_sse(self, events: list[dict]) -> None:
        self.send_response(200)
        self.send_header("Content-Type", "text/event-stream")
        self.send_header("Connection", "close")
        self.end_headers()
        for event in events:
            self.wfile.write(f"data: {json.dumps(event, ensure_ascii=False)}\n\n".encode("utf-8"))
            self.wfile.flush()

    def do_GET(self):  # noqa: N802
        if self.path == "/docs":
            self.send_response(200)
            self.send_header("Content-Length", "2")
            self.end_headers()
            self.wfile.write(b"ok")
        else:
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()

    def do_POST(self):  # noqa: N802
        length = int(self.headers.get("Content-Length", "0"))
        body = json.loads(self.rfile.read(length).decode("utf-8") or "{}")
        query = body.get("query", "")
        if query == "error":
            self._send_sse([{"type": "error", "message": "SQL 生成失败"}])
            return
        if query == "http500":
            self.send_response(500)
            self.send_header("Content-Length", "4")
            self.end_headers()
            self.wfile.write(b"boom")
            return
        self._send_sse(
            [
                {"type": "progress", "step": "生成SQL", "status": "running"},
                {"type": "sql", "content": "SELECT 1", "stage": "generate"},
                {"type": "progress", "step": "生成SQL", "status": "success"},
                {"type": "result", "data": [{"a": 1, "b": "x"}]},
            ]
        )


@pytest.fixture(scope="module")
def upstream_url():
    server = ThreadingHTTPServer(("127.0.0.1", 0), MockDataAgentHandler)
    thread = threading.Thread(target=server.serve_forever, daemon=True)
    thread.start()
    yield f"http://127.0.0.1:{server.server_address[1]}"
    server.shutdown()
    server.server_close()


def _client(upstream_url: str, timeout: float = 5.0) -> TestClient:
    return TestClient(create_app(upstream_url, timeout, PLUGIN_KEY), raise_server_exceptions=False)


def test_translates_all_native_events(upstream_url):
    client = _client(upstream_url)
    response = client.post("/ask", json={"query": "销售额"}, headers=CTX_HEADERS)
    assert response.status_code == 200
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [e.event for e in events] == [
        NexusEventType.META,
        NexusEventType.PROGRESS,
        NexusEventType.SQL,
        NexusEventType.PROGRESS,
        NexusEventType.TABLE,
        NexusEventType.DONE,
    ]
    assert events[0].data.traceId == "trace-data-1"
    assert events[-2].data.columns == ["a", "b"]
    assert events[-2].data.rows == [{"a": 1, "b": "x"}]


def test_native_error_event_maps_to_plugin_error(upstream_url):
    response = _client(upstream_url).post("/ask", json={"query": "error"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert events[-1].event is NexusEventType.ERROR
    assert events[-1].data.code == "PLUGIN_ERROR"
    assert "SQL" in events[-1].data.message


def test_upstream_http_error_maps_to_plugin_error(upstream_url):
    response = _client(upstream_url).post("/ask", json={"query": "http500"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert events[-1].event is NexusEventType.ERROR
    assert events[-1].data.code == "PLUGIN_ERROR"


def test_upstream_down_maps_to_plugin_unavailable():
    response = _client("http://127.0.0.1:1", 2.0).post("/ask", json={"query": "q"}, headers=CTX_HEADERS)
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert events[-1].event is NexusEventType.ERROR
    assert events[-1].data.code == "PLUGIN_UNAVAILABLE"


def test_health_reports_upstream(upstream_url):
    client = _client(upstream_url)
    assert client.get("/health").json()["status"] == "UP"
    down = TestClient(create_app("http://127.0.0.1:1", 1.0, PLUGIN_KEY), raise_server_exceptions=False)
    response = down.get("/health")
    assert response.status_code == 503
    assert response.json()["status"] == "DOWN"