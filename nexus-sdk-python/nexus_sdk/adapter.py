"""NexusAdapter FastAPI application factory."""

from __future__ import annotations

import asyncio
import logging
import time
from collections.abc import AsyncIterator, Awaitable, Callable
from pathlib import Path
from typing import Any

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse, StreamingResponse
from pydantic import BaseModel, ConfigDict, ValidationError, field_validator

from nexus_sdk.context import NexusContext, load_plugin_key, verify_plugin_key
from nexus_sdk.errors import ERROR_HTTP_STATUS, NexusApiError, NexusErrorCode
from nexus_sdk.events import EventStream, NexusEvent, NexusEventType
from nexus_sdk.manifest import PluginManifest, load_manifest
from nexus_sdk.sse import HEARTBEAT_COMMENT, encode_sse

LOGGER = logging.getLogger("nexus_sdk.adapter")

AskHandler = Callable[["AskRequest", NexusContext], AsyncIterator[NexusEvent]]

HealthProvider = Callable[[], Awaitable[dict[str, Any]]]


async def _missing_handler(_request: "AskRequest", _ctx: NexusContext) -> AsyncIterator[NexusEvent]:
    raise NexusApiError(NexusErrorCode.INTERNAL_ERROR, "no ask handler registered")
    yield  # pragma: no cover - makes this an async generator


class AskRequest(BaseModel):
    """Unified /ask request body (contract §2.4)."""

    model_config = ConfigDict(extra="forbid")

    query: str
    sessionId: str | None = None
    conversationId: str | None = None
    options: dict[str, Any] = {}

    @field_validator("query")
    @classmethod
    def _query_not_blank(cls, value: str) -> str:
        if not value or not value.strip():
            raise ValueError("query must not be blank")
        return value


class _ProtocolStream:
    """Guarantees meta-first, terminal done/error-last and exception-to-error mapping."""

    def __init__(
        self,
        adapter: "NexusAdapter",
        handler: AskHandler,
        ask_request: AskRequest,
        ctx: NexusContext,
        session_id: str,
    ) -> None:
        self._adapter = adapter
        self._handler = handler
        self._request = ask_request
        self._ctx = ctx
        self._session_id = session_id

    def _meta(self) -> NexusEvent:
        return EventStream.meta(
            message_id=self._ctx.message_id,
            session_id=self._session_id,
            plugin_id=self._adapter.manifest.id,
            trace_id=self._ctx.trace_id,
        )

    async def events(self) -> AsyncIterator[NexusEvent]:
        started = time.monotonic()
        meta_emitted = False
        terminal_emitted = False
        handler_stream: AsyncIterator[NexusEvent] | None = None
        try:
            handler_stream = self._handler(self._request, self._ctx)
            while not terminal_emitted:
                try:
                    event = await handler_stream.__anext__()
                except StopAsyncIteration:
                    break
                if not isinstance(event, NexusEvent):
                    raise TypeError(f"ask handler must yield NexusEvent, got {type(event).__name__}")

                if event.event is NexusEventType.META:
                    if meta_emitted:
                        LOGGER.warning("ignoring duplicate meta event traceId=%s", self._ctx.trace_id)
                        continue
                    meta_emitted = True
                    yield event
                    continue
                if not meta_emitted:
                    meta_emitted = True
                    yield self._meta()
                yield event
                if event.event in (NexusEventType.DONE, NexusEventType.ERROR):
                    terminal_emitted = True
        except NexusApiError as exc:
            LOGGER.warning(
                "ask failed traceId=%s code=%s message=%s",
                self._ctx.trace_id,
                exc.code.value,
                exc.message,
            )
            if not meta_emitted:
                meta_emitted = True
                yield self._meta()
            terminal_emitted = True
            yield EventStream.error(exc.code.value, exc.message, exc.detail)
        except (asyncio.TimeoutError, TimeoutError) as exc:
            LOGGER.warning("ask timeout traceId=%s error=%s", self._ctx.trace_id, exc)
            if not meta_emitted:
                meta_emitted = True
                yield self._meta()
            terminal_emitted = True
            yield EventStream.error(NexusErrorCode.PLUGIN_TIMEOUT.value, "plugin timed out", str(exc))
        except Exception as exc:  # noqa: BLE001 - adapter must always terminate the SSE stream
            LOGGER.exception("ask handler failed traceId=%s", self._ctx.trace_id)
            if not meta_emitted:
                meta_emitted = True
                yield self._meta()
            terminal_emitted = True
            yield EventStream.error(
                NexusErrorCode.INTERNAL_ERROR.value,
                "adapter internal error",
                f"{type(exc).__name__}: {exc}",
            )
        finally:
            if handler_stream is not None:
                try:
                    await handler_stream.aclose()
                except Exception:  # noqa: BLE001 - cleanup must not mask the stream outcome
                    LOGGER.warning("failed to close ask handler stream traceId=%s", self._ctx.trace_id)

        if not meta_emitted:
            yield self._meta()
        if not terminal_emitted:
            yield EventStream.done(elapsed_ms=int((time.monotonic() - started) * 1000))


async def iter_with_heartbeat(
    source: AsyncIterator[str], interval: float
) -> AsyncIterator[str]:
    """Wrap an SSE string iterator and emit ``: ping`` comments while it is idle."""
    if interval <= 0:
        async for item in source:
            yield item
        return

    queue: asyncio.Queue[tuple[str, Any]] = asyncio.Queue()

    async def pump() -> None:
        try:
            async for item in source:
                await queue.put(("item", item))
        except BaseException as exc:  # noqa: BLE001 - propagate to the consumer
            await queue.put(("exc", exc))
        finally:
            await queue.put(("end", None))

    task = asyncio.create_task(pump())
    try:
        while True:
            try:
                kind, value = await asyncio.wait_for(queue.get(), timeout=interval)
            except asyncio.TimeoutError:
                yield HEARTBEAT_COMMENT
                continue
            if kind == "item":
                yield value
            elif kind == "exc":
                raise value
            else:
                return
    finally:
        if not task.done():
            task.cancel()
            try:
                await task
            except (asyncio.CancelledError, Exception):  # noqa: BLE001
                pass


class NexusAdapter:
    """Adapter factory: manifest loading, context checks, /health /capabilities /ask, SSE heartbeat."""

    def __init__(
        self,
        manifest_path: str | Path | PluginManifest | None = None,
        *,
        manifest: PluginManifest | None = None,
        plugin_key_env: str = "NEXUS_PLUGIN_KEY",
        plugin_key: str | None = None,
        heartbeat_interval: float = 15.0,
        health_provider: HealthProvider | None = None,
    ) -> None:
        if manifest is not None:
            self.manifest = manifest
        elif manifest_path is not None:
            self.manifest = (
                manifest_path if isinstance(manifest_path, PluginManifest) else load_manifest(manifest_path)
            )
        else:
            raise ValueError("manifest_path or manifest is required")
        self.plugin_key_env = plugin_key_env
        self._plugin_key_override = plugin_key
        self.heartbeat_interval = heartbeat_interval
        self.health_provider = health_provider
        self._ask_handler: AskHandler | None = None

    @property
    def plugin_key(self) -> str | None:
        return load_plugin_key(self.plugin_key_env, self._plugin_key_override)

    def on_ask(self, handler: AskHandler) -> AskHandler:
        """Register the async generator handling POST /ask."""
        self._ask_handler = handler
        return handler

    def build_app(self) -> FastAPI:
        app = FastAPI(title=f"NexusAI Adapter - {self.manifest.name}", version=self.manifest.version)
        self._install_exception_handlers(app)
        self._register_routes(app)
        return app

    def _install_exception_handlers(self, app: FastAPI) -> None:
        @app.exception_handler(NexusApiError)
        async def handle_api_error(_request: Request, exc: NexusApiError) -> JSONResponse:
            return JSONResponse(status_code=exc.http_status, content=exc.to_body())

        @app.exception_handler(RequestValidationError)
        async def handle_validation_error(_request: Request, exc: RequestValidationError) -> JSONResponse:
            return JSONResponse(
                status_code=ERROR_HTTP_STATUS[NexusErrorCode.INVALID_ARGUMENT],
                content={
                    "code": NexusErrorCode.INVALID_ARGUMENT.value,
                    "message": "request validation failed",
                    "detail": str(exc.errors()),
                },
            )

    def _register_routes(self, app: FastAPI) -> None:
        manifest = self.manifest
        ask_config = manifest.api.get("ask", {})
        ask_path = str(ask_config.get("path", "/ask"))

        @app.get(manifest.runtime.healthPath or "/health")
        async def health() -> Any:
            payload: dict[str, Any] = {"status": "UP", "pluginId": manifest.id, "version": manifest.version}
            if self.health_provider is not None:
                extra = await self.health_provider()
                payload.update(extra)
            if payload.get("status") != "UP":
                return JSONResponse(status_code=503, content=payload)
            return payload

        @app.get("/capabilities")
        async def capabilities() -> dict[str, Any]:
            return {
                "pluginId": manifest.id,
                "version": manifest.version,
                "capabilities": manifest.capabilities,
                "api": manifest.api,
            }

        @app.post(ask_path)
        async def ask(request: Request) -> StreamingResponse:
            verify_plugin_key(request.headers, self.plugin_key)
            ask_request = await self._parse_ask_request(request)
            ctx = NexusContext.from_headers(request.headers)
            session_id = ask_request.sessionId or ctx.session_id
            handler = self._ask_handler or _missing_handler

            protocol = _ProtocolStream(self, handler, ask_request, ctx, session_id)

            async def sse_source() -> AsyncIterator[str]:
                async for event in protocol.events():
                    yield encode_sse(event)

            return StreamingResponse(
                iter_with_heartbeat(sse_source(), self.heartbeat_interval),
                media_type="text/event-stream",
                headers={
                    "Cache-Control": "no-cache",
                    "Connection": "keep-alive",
                    "X-Accel-Buffering": "no",
                },
            )

    @staticmethod
    async def _parse_ask_request(request: Request) -> AskRequest:
        try:
            payload = await request.json()
        except Exception as exc:  # noqa: BLE001
            raise NexusApiError(NexusErrorCode.INVALID_ARGUMENT, "request body must be valid JSON", str(exc))
        if not isinstance(payload, dict):
            raise NexusApiError(NexusErrorCode.INVALID_ARGUMENT, "request body must be a JSON object")
        try:
            return AskRequest.model_validate(payload)
        except ValidationError as exc:
            raise NexusApiError(
                NexusErrorCode.INVALID_ARGUMENT,
                "request validation failed",
                str(exc.errors()),
            )


def create_app(
    manifest_path: str | Path,
    handler: AskHandler,
    *,
    plugin_key_env: str = "NEXUS_PLUGIN_KEY",
    plugin_key: str | None = None,
    heartbeat_interval: float = 15.0,
    health_provider: HealthProvider | None = None,
) -> FastAPI:
    """Convenience factory for small adapters and the mock adapter."""
    adapter = NexusAdapter(
        manifest_path=manifest_path,
        plugin_key_env=plugin_key_env,
        plugin_key=plugin_key,
        heartbeat_interval=heartbeat_interval,
        health_provider=health_provider,
    )
    adapter.on_ask(handler)
    return adapter.build_app()