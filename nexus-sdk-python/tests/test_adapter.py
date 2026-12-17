from __future__ import annotations

import asyncio
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from nexus_sdk import (
    AskRequest,
    EventStream,
    NexusAdapter,
    NexusApiError,
    NexusContext,
    NexusErrorCode,
    decode_sse,
    validate_event_sequence,
)
from nexus_sdk.events import NexusEventType

REPO_ROOT = Path(__file__).resolve().parents[2]
MOCK_MANIFEST = REPO_ROOT / "plugins" / "mock-adapter" / "nexus-plugin.yaml"
PLUGIN_KEY = "test-plugin-key"


def _ctx_headers(**overrides: str) -> dict[str, str]:
    headers = {
        "X-Nexus-Plugin-Key": PLUGIN_KEY,
        "X-Nexus-Tenant-Id": "tenant-1",
        "X-Nexus-User-Id": "user-1",
        "X-Nexus-Trace-Id": "trace-123",
        "X-Nexus-Session-Id": "sess-1",
        "X-Nexus-User-Name": "tester",
    }
    headers.update(overrides)
    return headers


async def _basic_handler(request: AskRequest, ctx: NexusContext):
    yield EventStream.progress([{"key": "step-1", "title": "步骤一", "status": "running"}])
    yield EventStream.text(f"回答：{request.query}")
    yield EventStream.done(elapsed_ms=5)


def _make_app(handler=_basic_handler, *, plugin_key: str | None = PLUGIN_KEY, heartbeat: float = 0.0):
    adapter = NexusAdapter(
        manifest_path=MOCK_MANIFEST,
        plugin_key_env="NEXUS_TEST_PLUGIN_KEY",
        plugin_key=plugin_key,
        heartbeat_interval=heartbeat,
    )
    adapter.on_ask(handler)
    return adapter.build_app()


def test_health_and_capabilities_need_no_plugin_key() -> None:
    client = TestClient(_make_app())
    health = client.get("/health")
    assert health.status_code == 200
    assert health.json() == {"status": "UP", "pluginId": "mock-adapter", "version": "1.0.0"}

    capabilities = client.get("/capabilities")
    assert capabilities.status_code == 200
    body = capabilities.json()
    assert body["pluginId"] == "mock-adapter"
    assert body["capabilities"] == ["demo", "mock-stream"]
    assert body["api"]["ask"]["path"] == "/ask"


@pytest.mark.parametrize("headers", [{}, {"X-Nexus-Plugin-Key": "wrong-key"}])
def test_missing_or_wrong_plugin_key_returns_401(headers: dict[str, str]) -> None:
    client = TestClient(_make_app())
    response = client.post("/ask", json={"query": "hi"}, headers=headers)
    assert response.status_code == 401
    body = response.json()
    assert body["code"] == "UNAUTHORIZED"
    assert "plugin" in body["message"].lower()


def test_unconfigured_plugin_key_fails_closed(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.delenv("NEXUS_TEST_PLUGIN_KEY", raising=False)
    client = TestClient(_make_app(plugin_key=None))
    response = client.post("/ask", json={"query": "hi"}, headers=_ctx_headers(**{"X-Nexus-Plugin-Key": "anything"}))
    assert response.status_code == 401
    assert response.json()["code"] == "UNAUTHORIZED"


def test_ask_streams_meta_progress_text_done() -> None:
    client = TestClient(_make_app())
    response = client.post("/ask", json={"query": "统计销售额"}, headers=_ctx_headers())
    assert response.status_code == 200
    assert response.headers["content-type"].startswith("text/event-stream")
    assert response.headers["cache-control"] == "no-cache"

    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [event.event for event in events] == [
        NexusEventType.META,
        NexusEventType.PROGRESS,
        NexusEventType.TEXT,
        NexusEventType.DONE,
    ]
    meta = events[0].data
    assert meta.pluginId == "mock-adapter"
    assert meta.traceId == "trace-123"
    assert meta.sessionId == "sess-1"
    assert meta.messageId
    assert events[1].data.steps[0].key == "step-1"
    assert events[2].data.delta == "回答：统计销售额"
    assert events[3].data.elapsedMs == 5


def test_request_session_id_overrides_header_session() -> None:
    client = TestClient(_make_app())
    response = client.post(
        "/ask",
        json={"query": "q", "sessionId": "body-session", "conversationId": "conv-1", "options": {}},
        headers=_ctx_headers(),
    )
    events = decode_sse(response.text)
    assert events[0].data.sessionId == "body-session"


def test_handler_receives_request_and_context() -> None:
    captured: dict[str, object] = {}

    async def handler(request: AskRequest, ctx: NexusContext):
        captured["query"] = request.query
        captured["options"] = request.options
        captured["tenant"] = ctx.tenant_id
        captured["user"] = ctx.user_id
        captured["user_name"] = ctx.user_name
        captured["trace"] = ctx.trace_id
        captured["mapped"] = ctx.mapped_session_id()
        yield EventStream.text("ok")

    client = TestClient(_make_app(handler))
    response = client.post(
        "/ask",
        json={"query": "hello", "options": {"k": "v"}},
        headers=_ctx_headers(),
    )
    assert response.status_code == 200
    assert captured == {
        "query": "hello",
        "options": {"k": "v"},
        "tenant": "tenant-1",
        "user": "user-1",
        "user_name": "tester",
        "trace": "trace-123",
        "mapped": "tenant-1:user-1:sess-1",
    }


def test_handler_without_terminal_gets_done_injected() -> None:
    async def handler(request: AskRequest, ctx: NexusContext):
        yield EventStream.text("partial")

    client = TestClient(_make_app(handler))
    response = client.post("/ask", json={"query": "q"}, headers=_ctx_headers())
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [event.event for event in events] == [NexusEventType.META, NexusEventType.TEXT, NexusEventType.DONE]


def test_handler_supplied_meta_is_not_duplicated_and_post_terminal_events_are_ignored() -> None:
    async def handler(request: AskRequest, ctx: NexusContext):
        yield EventStream.meta("custom-msg", "custom-session", "mock-adapter", "custom-trace")
        yield EventStream.text("answer")
        yield EventStream.done()
        yield EventStream.text("must not be sent")

    client = TestClient(_make_app(handler))
    response = client.post("/ask", json={"query": "q"}, headers=_ctx_headers())
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [event.event for event in events] == [
        NexusEventType.META,
        NexusEventType.TEXT,
        NexusEventType.DONE,
    ]
    assert events[0].data.messageId == "custom-msg"
    assert events[1].data.delta == "answer"


@pytest.mark.parametrize(
    ("raised", "expected_code"),
    [
        (NexusApiError(NexusErrorCode.PLUGIN_UNAVAILABLE, "upstream down"), "PLUGIN_UNAVAILABLE"),
        (NexusApiError(NexusErrorCode.PLUGIN_ERROR, "business error", "detail"), "PLUGIN_ERROR"),
        (asyncio.TimeoutError(), "PLUGIN_TIMEOUT"),
        (RuntimeError("boom"), "INTERNAL_ERROR"),
    ],
)
def test_handler_exceptions_become_error_event_after_meta(raised: BaseException, expected_code: str) -> None:
    async def handler(request: AskRequest, ctx: NexusContext):
        yield EventStream.text("before failure")
        raise raised

    client = TestClient(_make_app(handler))
    response = client.post("/ask", json={"query": "q"}, headers=_ctx_headers())
    assert response.status_code == 200
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [event.event for event in events] == [
        NexusEventType.META,
        NexusEventType.TEXT,
        NexusEventType.ERROR,
    ]
    assert events[-1].data.code == expected_code


def test_exception_before_first_event_still_emits_meta_first() -> None:
    async def handler(request: AskRequest, ctx: NexusContext):
        raise NexusApiError(NexusErrorCode.PLUGIN_UNAVAILABLE, "cannot connect")
        yield  # pragma: no cover - makes this an async generator

    client = TestClient(_make_app(handler))
    response = client.post("/ask", json={"query": "q"}, headers=_ctx_headers())
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [event.event for event in events] == [NexusEventType.META, NexusEventType.ERROR]
    assert events[-1].data.code == "PLUGIN_UNAVAILABLE"


def test_invalid_request_returns_400_invalid_argument() -> None:
    client = TestClient(_make_app())
    bad_json = client.post("/ask", content="{broken", headers={**_ctx_headers(), "Content-Type": "application/json"})
    assert bad_json.status_code == 400
    assert bad_json.json()["code"] == "INVALID_ARGUMENT"

    missing_query = client.post("/ask", json={"options": {}}, headers=_ctx_headers())
    assert missing_query.status_code == 400
    assert missing_query.json()["code"] == "INVALID_ARGUMENT"

    blank_query = client.post("/ask", json={"query": "   "}, headers=_ctx_headers())
    assert blank_query.status_code == 400
    assert blank_query.json()["code"] == "INVALID_ARGUMENT"

    extra_field = client.post("/ask", json={"query": "q", "unknown": 1}, headers=_ctx_headers())
    assert extra_field.status_code == 400
    assert extra_field.json()["code"] == "INVALID_ARGUMENT"


def test_missing_context_header_returns_400() -> None:
    client = TestClient(_make_app())
    headers = _ctx_headers()
    del headers["X-Nexus-User-Id"]
    response = client.post("/ask", json={"query": "q"}, headers=headers)
    assert response.status_code == 400
    body = response.json()
    assert body["code"] == "INVALID_ARGUMENT"
    assert "X-Nexus-User-Id" in body["message"]


def test_heartbeat_comment_is_emitted_while_handler_is_slow() -> None:
    async def slow_handler(request: AskRequest, ctx: NexusContext):
        await asyncio.sleep(0.12)
        yield EventStream.text("slow answer")
        yield EventStream.done()

    client = TestClient(_make_app(slow_handler, heartbeat=0.03))
    response = client.post("/ask", json={"query": "q"}, headers=_ctx_headers())
    assert response.status_code == 200
    assert ": ping" in response.text
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert [event.event for event in events] == [
        NexusEventType.META,
        NexusEventType.TEXT,
        NexusEventType.DONE,
    ]


def test_no_handler_registered_returns_error_event() -> None:
    adapter = NexusAdapter(manifest_path=MOCK_MANIFEST, plugin_key=PLUGIN_KEY, heartbeat_interval=0)
    client = TestClient(adapter.build_app())
    response = client.post("/ask", json={"query": "q"}, headers=_ctx_headers())
    events = decode_sse(response.text)
    validate_event_sequence(events)
    assert events[-1].event is NexusEventType.ERROR
    assert events[-1].data.code == "INTERNAL_ERROR"