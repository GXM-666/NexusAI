"""Unified conversation event protocol models and constructors (contract §3)."""

from __future__ import annotations

import time
from enum import Enum
from typing import Any, Literal, Union

from pydantic import BaseModel, ConfigDict

from nexus_sdk.errors import NexusErrorCode


class NexusEventType(str, Enum):
    META = "meta"
    PROGRESS = "progress"
    TEXT = "text"
    SQL = "sql"
    TABLE = "table"
    CHART = "chart"
    CITATION = "citation"
    LOG = "log"
    DONE = "done"
    ERROR = "error"


class _Payload(BaseModel):
    model_config = ConfigDict(extra="forbid")


class MetaPayload(_Payload):
    messageId: str
    sessionId: str
    pluginId: str
    traceId: str


class ProgressStep(_Payload):
    key: str
    title: str
    status: Literal["running", "success", "error"]
    elapsedMs: int | None = None


class ProgressPayload(_Payload):
    steps: list[ProgressStep]


class TextPayload(_Payload):
    delta: str


class SqlPayload(_Payload):
    sql: str
    stage: Literal["generate", "correct"]
    dialect: str | None = None


class TablePayload(_Payload):
    columns: list[str]
    rows: list[dict[str, Any]]
    total: int | None = None
    truncated: bool | None = None


class ChartPayload(_Payload):
    type: str
    option: dict[str, Any]


class CitationPayload(_Payload):
    title: str
    snippet: str
    docId: str | None = None
    chunkId: str | None = None
    score: float | None = None


class LogPayload(_Payload):
    title: str
    detail: str | None = None
    node: str | None = None


class Usage(_Payload):
    promptTokens: int | None = None
    completionTokens: int | None = None


class DonePayload(_Payload):
    elapsedMs: int | None = None
    usage: Usage | None = None


class ErrorPayload(_Payload):
    code: str
    message: str
    detail: str | None = None


EventPayload = Union[
    MetaPayload,
    ProgressPayload,
    TextPayload,
    SqlPayload,
    TablePayload,
    ChartPayload,
    CitationPayload,
    LogPayload,
    DonePayload,
    ErrorPayload,
]

PAYLOAD_MODEL_BY_EVENT: dict[NexusEventType, type[_Payload]] = {
    NexusEventType.META: MetaPayload,
    NexusEventType.PROGRESS: ProgressPayload,
    NexusEventType.TEXT: TextPayload,
    NexusEventType.SQL: SqlPayload,
    NexusEventType.TABLE: TablePayload,
    NexusEventType.CHART: ChartPayload,
    NexusEventType.CITATION: CitationPayload,
    NexusEventType.LOG: LogPayload,
    NexusEventType.DONE: DonePayload,
    NexusEventType.ERROR: ErrorPayload,
}


class NexusEvent(BaseModel):
    """One SSE event: event name + typed payload."""

    model_config = ConfigDict(extra="forbid", arbitrary_types_allowed=True)

    event: NexusEventType
    data: EventPayload

    def __init__(self, event: NexusEventType | str, data: BaseModel | dict[str, Any]) -> None:
        event_type = NexusEventType(event) if not isinstance(event, NexusEventType) else event
        model_cls = PAYLOAD_MODEL_BY_EVENT[event_type]
        payload = data if isinstance(data, model_cls) else model_cls.model_validate(data)
        super().__init__(event=event_type, data=payload)

    def to_sse(self) -> str:
        from nexus_sdk.sse import encode_sse

        return encode_sse(self)


class EventSequenceError(ValueError):
    """Raised when an event stream violates protocol ordering constraints."""


def validate_event_sequence(events: list[NexusEvent] | tuple[NexusEvent, ...]) -> None:
    """Validate meta-first, single terminal done/error-last constraints."""
    if not events:
        raise EventSequenceError("event stream is empty; must start with meta and end with done or error")

    if events[0].event is not NexusEventType.META:
        raise EventSequenceError(f"first event must be meta, got {events[0].event.value}")

    meta_indices = [index for index, item in enumerate(events) if item.event is NexusEventType.META]
    if meta_indices != [0]:
        raise EventSequenceError("meta must appear exactly once and only as the first event")

    terminal = [
        (index, item.event.value)
        for index, item in enumerate(events)
        if item.event in (NexusEventType.DONE, NexusEventType.ERROR)
    ]
    last_index = len(events) - 1
    if any(index != last_index for index, _ in terminal):
        raise EventSequenceError("done/error is terminal: no events may follow it and only one may appear")
    if not terminal:
        raise EventSequenceError("event stream must end with done or error")

    last_event = events[-1]
    if last_event.event is NexusEventType.ERROR:
        code = last_event.data.code  # type: ignore[union-attr]
        valid_codes = {item.value for item in NexusErrorCode}
        if code not in valid_codes:
            raise EventSequenceError(f"error.code must be a platform error code, got {code!r}")


class EventStream:
    """Constructors for unified protocol events."""

    @staticmethod
    def meta(message_id: str, session_id: str, plugin_id: str, trace_id: str) -> NexusEvent:
        return NexusEvent(
            NexusEventType.META,
            MetaPayload(messageId=message_id, sessionId=session_id, pluginId=plugin_id, traceId=trace_id),
        )

    @staticmethod
    def progress(steps: list[ProgressStep] | list[dict[str, Any]]) -> NexusEvent:
        typed_steps = [step if isinstance(step, ProgressStep) else ProgressStep.model_validate(step) for step in steps]
        return NexusEvent(NexusEventType.PROGRESS, ProgressPayload(steps=typed_steps))

    @staticmethod
    def text(delta: str) -> NexusEvent:
        return NexusEvent(NexusEventType.TEXT, TextPayload(delta=delta))

    @staticmethod
    def sql(sql: str, stage: Literal["generate", "correct"], dialect: str | None = None) -> NexusEvent:
        return NexusEvent(NexusEventType.SQL, SqlPayload(sql=sql, stage=stage, dialect=dialect))

    @staticmethod
    def table(
        rows: list[dict[str, Any]],
        columns: list[str] | None = None,
        total: int | None = None,
        truncated: bool | None = None,
    ) -> NexusEvent:
        resolved_columns = list(columns) if columns is not None else (list(rows[0].keys()) if rows else [])
        return NexusEvent(
            NexusEventType.TABLE,
            TablePayload(columns=resolved_columns, rows=rows, total=total, truncated=truncated),
        )

    @staticmethod
    def chart(chart_type: str, option: dict[str, Any]) -> NexusEvent:
        return NexusEvent(NexusEventType.CHART, ChartPayload(type=chart_type, option=option))

    @staticmethod
    def citation(
        title: str,
        snippet: str,
        doc_id: str | None = None,
        chunk_id: str | None = None,
        score: float | None = None,
    ) -> NexusEvent:
        return NexusEvent(
            NexusEventType.CITATION,
            CitationPayload(title=title, snippet=snippet, docId=doc_id, chunkId=chunk_id, score=score),
        )

    @staticmethod
    def log(title: str, detail: str | None = None, node: str | None = None) -> NexusEvent:
        return NexusEvent(NexusEventType.LOG, LogPayload(title=title, detail=detail, node=node))

    @staticmethod
    def done(elapsed_ms: int | None = None, usage: Usage | dict[str, Any] | None = None) -> NexusEvent:
        usage_model = None
        if isinstance(usage, Usage):
            usage_model = usage
        elif usage is not None:
            usage_model = Usage.model_validate(usage)
        return NexusEvent(NexusEventType.DONE, DonePayload(elapsedMs=elapsed_ms, usage=usage_model))

    @staticmethod
    def error(code: str, message: str, detail: str | None = None) -> NexusEvent:
        return NexusEvent(NexusEventType.ERROR, ErrorPayload(code=code, message=message, detail=detail))


class StepTracker:
    """Aggregate progress steps by key, preserving first-seen order."""

    def __init__(self) -> None:
        self._steps: dict[str, dict[str, Any]] = {}
        self._started_at: dict[str, float] = {}

    def update(
        self,
        key: str,
        title: str | None = None,
        status: Literal["running", "success", "error"] = "running",
        elapsed_ms: int | None = None,
    ) -> ProgressPayload:
        now = time.monotonic()
        if key not in self._steps:
            self._started_at[key] = now
            self._steps[key] = {"key": key, "title": title or key, "status": status, "elapsedMs": None}
        step = self._steps[key]
        if title:
            step["title"] = title
        step["status"] = status
        if elapsed_ms is not None:
            step["elapsedMs"] = elapsed_ms
        elif status in ("success", "error"):
            step["elapsedMs"] = int((now - self._started_at[key]) * 1000)
        return self.payload

    @property
    def payload(self) -> ProgressPayload:
        return ProgressPayload(steps=[ProgressStep.model_validate(item) for item in self._steps.values()])

    def event(self, key: str | None = None, **kwargs: Any) -> NexusEvent:
        if key is not None:
            self.update(key, **kwargs)
        return EventStream.progress(self.payload.steps)