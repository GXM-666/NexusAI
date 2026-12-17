"""SSE encoding/decoding for the unified conversation event protocol."""

from __future__ import annotations

import json
from typing import Any

from pydantic import BaseModel

from nexus_sdk.events import NexusEvent, NexusEventType

HEARTBEAT_COMMENT = ": ping\n\n"


class SSEProtocolError(ValueError):
    """Raised when an SSE frame cannot be decoded into a unified event."""


def _event_name(event: NexusEventType | str) -> str:
    return event.value if isinstance(event, NexusEventType) else str(event)


def encode_sse(event: NexusEvent | NexusEventType | str, data: BaseModel | dict[str, Any] | None = None) -> str:
    """Encode one event into an SSE frame: ``event: <type>\\ndata: <json>\\n\\n``."""
    if isinstance(event, NexusEvent):
        name = event.event.value
        payload: dict[str, Any] = event.data.model_dump(exclude_none=True, mode="json")
    else:
        name = _event_name(event)
        if data is None:
            raise SSEProtocolError("data is required when encoding a raw event")
        if isinstance(data, BaseModel):
            payload = data.model_dump(exclude_none=True, mode="json")
        else:
            payload = data
    encoded = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    return f"event: {name}\ndata: {encoded}\n\n"


def decode_sse_block(block: str) -> NexusEvent | None:
    """Decode a single SSE block. Returns None for comment-only/empty blocks."""
    event_name: str | None = None
    data_lines: list[str] = []
    for raw_line in block.replace("\r\n", "\n").replace("\r", "\n").split("\n"):
        if not raw_line or raw_line.startswith(":"):
            continue
        field, sep, value = raw_line.partition(":")
        if not sep:
            field, value = raw_line, ""
        if value.startswith(" "):
            value = value[1:]
        if field == "event":
            event_name = value
        elif field == "data":
            data_lines.append(value)

    if event_name is None and not data_lines:
        return None
    if event_name is None:
        raise SSEProtocolError("SSE frame is missing the event name")
    if not data_lines:
        raise SSEProtocolError(f"SSE event {event_name!r} is missing data")
    try:
        event_type = NexusEventType(event_name)
    except ValueError as exc:
        raise SSEProtocolError(f"unknown event type: {event_name!r}") from exc
    try:
        payload = json.loads("\n".join(data_lines))
    except json.JSONDecodeError as exc:
        raise SSEProtocolError(f"invalid JSON data for event {event_name!r}: {exc}") from exc
    if not isinstance(payload, dict):
        raise SSEProtocolError(f"event data must be a JSON object for event {event_name!r}")
    return NexusEvent(event_type, payload)


def decode_sse(sse_text: str) -> list[NexusEvent]:
    """Decode a complete SSE body into events (comment/ping lines are skipped)."""
    normalized = sse_text.replace("\r\n", "\n").replace("\r", "\n")
    events: list[NexusEvent] = []
    for block in normalized.split("\n\n"):
        if not block.strip():
            continue
        decoded = decode_sse_block(block)
        if decoded is not None:
            events.append(decoded)
    return events


def decode_event(frame: str) -> NexusEvent | None:
    """Decode exactly one SSE frame."""
    return decode_sse_block(frame.replace("\r\n", "\n").replace("\r", "\n"))


class SSEDecoder:
    """Incremental SSE decoder for chunked streams."""

    def __init__(self) -> None:
        self._buffer = ""

    def feed(self, chunk: str | bytes) -> list[NexusEvent]:
        if isinstance(chunk, bytes):
            chunk = chunk.decode("utf-8")
        self._buffer = (self._buffer + chunk).replace("\r\n", "\n").replace("\r", "\n")
        events: list[NexusEvent] = []
        while "\n\n" in self._buffer:
            block, self._buffer = self._buffer.split("\n\n", 1)
            if not block.strip():
                continue
            decoded = decode_sse_block(block)
            if decoded is not None:
                events.append(decoded)
        return events

    def flush(self) -> list[NexusEvent]:
        remainder = self._buffer
        self._buffer = ""
        if not remainder.strip():
            return []
        decoded = decode_sse_block(remainder)
        return [decoded] if decoded is not None else []