from __future__ import annotations

import json

import pytest

from nexus_sdk.events import (
    EventSequenceError,
    EventStream,
    NexusEvent,
    NexusEventType,
    ProgressStep,
    StepTracker,
    Usage,
    validate_event_sequence,
)
from nexus_sdk.sse import (
    HEARTBEAT_COMMENT,
    SSEDecoder,
    SSEProtocolError,
    decode_event,
    decode_sse,
    encode_sse,
)


def _all_events() -> list[NexusEvent]:
    return [
        EventStream.meta("msg-1", "sess-1", "mock-adapter", "trace-1"),
        EventStream.progress([{"key": "step-1", "title": "准备数据", "status": "running"}]),
        EventStream.text("你好"),
        EventStream.sql("SELECT region, SUM(amount) FROM sales GROUP BY region", "generate", "mysql"),
        EventStream.table([{"region": "华东", "total": 120.5}], total=1, truncated=False),
        EventStream.chart("bar", {"xAxis": {"type": "category", "data": ["华东"]}}),
        EventStream.citation("制度文档", "相关片段", doc_id="doc-1", chunk_id="chunk-1", score=0.91),
        EventStream.log("节点完成", detail="耗时 12ms", node="retrieve"),
        EventStream.done(1234, Usage(promptTokens=10, completionTokens=20)),
        EventStream.error("PLUGIN_ERROR", "上游失败", "connection reset"),
    ]


@pytest.mark.parametrize("event", _all_events(), ids=lambda item: item.event.value)
def test_encode_decode_roundtrip_preserves_event_and_payload(event: NexusEvent) -> None:
    frame = encode_sse(event)
    assert frame.startswith(f"event: {event.event.value}\ndata: ")
    assert frame.endswith("\n\n")

    decoded = decode_event(frame)
    assert decoded is not None
    assert decoded.event is event.event
    assert decoded.data == event.data


def test_optional_fields_are_omitted_and_absent_on_decode() -> None:
    frame = encode_sse(EventStream.text("hi"))
    payload = json.loads(frame.split("data: ", 1)[1].strip())
    assert payload == {"delta": "hi"}

    done = decode_event(encode_sse(EventStream.done()))
    assert done is not None
    assert done.data.model_dump(exclude_none=True) == {}

    table = decode_event(encode_sse(EventStream.table([{"a": 1}, {"a": 2}, {"a": 2}])))
    assert table is not None
    assert table.data.columns == ["a"]
    assert table.data.rows == [{"a": 1}, {"a": 2}, {"a": 2}]
    assert "total" not in table.data.model_dump(exclude_none=True)


def test_unicode_payload_is_encoded_readable() -> None:
    frame = encode_sse(EventStream.text("各地区销售总额：华东"))
    assert "各地区销售总额：华东" in frame
    decoded = decode_event(frame)
    assert decoded is not None
    assert decoded.data.delta == "各地区销售总额：华东"


def test_full_valid_stream_passes_sequence_validation() -> None:
    events = [
        EventStream.meta("m1", "s1", "mock-adapter", "t1"),
        EventStream.progress([{"key": "step-1", "title": "步骤", "status": "running"}]),
        EventStream.text("ok"),
        EventStream.done(elapsed_ms=5),
    ]
    validate_event_sequence(events)

    error_stream = [
        EventStream.meta("m1", "s1", "mock-adapter", "t1"),
        EventStream.error("PLUGIN_ERROR", "boom"),
    ]
    validate_event_sequence(error_stream)


@pytest.mark.parametrize(
    ("events", "fragment"),
    [
        ([], "empty"),
        ([EventStream.text("no meta")], "first event must be meta"),
        (
            [EventStream.meta("m", "s", "p", "t"), EventStream.text("x")],
            "must end with done or error",
        ),
        (
            [
                EventStream.meta("m", "s", "p", "t"),
                EventStream.done(),
                EventStream.text("after done"),
            ],
            "terminal",
        ),
        (
            [
                EventStream.meta("m", "s", "p", "t"),
                EventStream.error("PLUGIN_ERROR", "x"),
                EventStream.done(),
            ],
            "terminal",
        ),
        (
            [
                EventStream.meta("m", "s", "p", "t"),
                EventStream.text("x"),
                EventStream.meta("m2", "s", "p", "t"),
                EventStream.done(),
            ],
            "meta",
        ),
        (
            [
                EventStream.meta("m", "s", "p", "t"),
                EventStream.error("NOT_A_CODE", "x"),
            ],
            "platform error code",
        ),
    ],
)
def test_invalid_sequence_is_rejected(events: list[NexusEvent], fragment: str) -> None:
    with pytest.raises(EventSequenceError, match=fragment):
        validate_event_sequence(events)


def test_incremental_decoder_handles_arbitrary_chunks_and_heartbeats() -> None:
    stream = HEARTBEAT_COMMENT + "".join(
        encode_sse(item)
        for item in [
            EventStream.meta("m1", "s1", "mock-adapter", "t1"),
            EventStream.progress([{"key": "a", "title": "A", "status": "running"}]),
            EventStream.text("hello"),
            EventStream.text(" world"),
            EventStream.done(elapsed_ms=10),
        ]
    ) + HEARTBEAT_COMMENT

    decoder = SSEDecoder()
    decoded: list[NexusEvent] = []
    for index in range(0, len(stream), 7):
        decoded.extend(decoder.feed(stream[index : index + 7]))
    decoded.extend(decoder.flush())

    assert [event.event for event in decoded] == [
        NexusEventType.META,
        NexusEventType.PROGRESS,
        NexusEventType.TEXT,
        NexusEventType.TEXT,
        NexusEventType.DONE,
    ]
    assert decoded[2].data.delta == "hello"
    assert decoded[3].data.delta == " world"
    validate_event_sequence(decoded)


def test_decode_skips_comment_only_blocks_and_supports_crlf() -> None:
    body = (HEARTBEAT_COMMENT + encode_sse(EventStream.text("ok"))).replace("\n", "\r\n")
    events = decode_sse(body)
    assert len(events) == 1
    assert events[0].event is NexusEventType.TEXT


def test_decode_rejects_unknown_event_and_missing_data() -> None:
    with pytest.raises(SSEProtocolError, match="unknown event type"):
        decode_event("event: nope\ndata: {}\n\n")
    with pytest.raises(SSEProtocolError, match="missing data"):
        decode_event("event: text\n\n")
    with pytest.raises(SSEProtocolError, match="missing the event name"):
        decode_event("data: {}\n\n")
    with pytest.raises(SSEProtocolError, match="invalid JSON"):
        decode_event("event: text\ndata: {broken\n\n")


def test_payload_unknown_fields_are_rejected() -> None:
    with pytest.raises(Exception):
        NexusEvent(NexusEventType.TEXT, {"delta": "x", "extra": 1})
    frame = "event: text\ndata: {\"delta\":\"x\",\"extra\":1}\n\n"
    with pytest.raises(Exception):
        decode_event(frame)


def test_step_tracker_aggregates_by_key_and_preserves_order() -> None:
    tracker = StepTracker()
    tracker.update("a", title="第一步", status="running")
    tracker.update("b", title="第二步", status="running")
    tracker.update("a", status="success", elapsed_ms=12)
    tracker.update("b", status="error")

    payload = tracker.payload
    assert [step.key for step in payload.steps] == ["a", "b"]
    assert [step.status for step in payload.steps] == ["success", "error"]
    assert payload.steps[0].elapsedMs == 12
    assert payload.steps[1].elapsedMs is not None
    assert payload.steps[1].title == "第二步"

    event = tracker.event("c", title="第三步", status="running")
    assert event.event is NexusEventType.PROGRESS
    assert [step.key for step in event.data.steps] == ["a", "b", "c"]


def test_progress_step_validation_and_constructor_types() -> None:
    event = EventStream.progress([ProgressStep(key="k", title="T", status="running")])
    assert isinstance(event.data.steps[0], ProgressStep)
    with pytest.raises(Exception):
        EventStream.progress([{"key": "k", "title": "T", "status": "done"}])