"""NexusAI ask-data adapter: translates data-agent SSE into the unified event protocol."""

from __future__ import annotations

import json
import logging
import os
from pathlib import Path

import httpx

from nexus_sdk import (
    AskRequest,
    EventStream,
    NexusAdapter,
    NexusApiError,
    NexusContext,
    NexusErrorCode,
    StepTracker,
)

LOGGER = logging.getLogger("nexus.askdata.adapter")

MANIFEST_PATH = Path(__file__).resolve().parents[1] / "nexus-plugin.yaml"


def create_app(
    data_agent_base_url: str | None = None,
    timeout_seconds: float | None = None,
    plugin_key: str | None = None,
):
    base_url = (data_agent_base_url or os.environ.get("DATA_AGENT_BASE_URL", "http://data-agent:8000")).rstrip("/")
    timeout = float(timeout_seconds if timeout_seconds is not None else os.environ.get("DATA_AGENT_TIMEOUT_SECONDS", "120"))

    async def health() -> dict:
        healthy = False
        try:
            async with httpx.AsyncClient(timeout=2.5, trust_env=False) as client:
                response = await client.get(f"{base_url}/docs")
                healthy = response.status_code < 500
        except Exception:  # noqa: BLE001
            healthy = False
        return {"status": "UP" if healthy else "DOWN", "upstream": "UP" if healthy else "DOWN"}

    adapter = NexusAdapter(
        manifest_path=MANIFEST_PATH,
        plugin_key_env="NEXUS_PLUGIN_KEY",
        plugin_key=plugin_key,
        heartbeat_interval=15.0,
        health_provider=health,
    )

    @adapter.on_ask
    async def handle_ask(request: AskRequest, ctx: NexusContext):
        tracker = StepTracker()
        try:
            async with httpx.AsyncClient(timeout=httpx.Timeout(timeout, connect=5.0), trust_env=False) as client:
                async with client.stream(
                    "POST", f"{base_url}/api/query", json={"query": request.query}
                ) as response:
                    if response.status_code >= 400:
                        body = (await response.aread()).decode("utf-8", errors="replace")
                        raise NexusApiError(
                            NexusErrorCode.PLUGIN_ERROR,
                            f"data-agent returned HTTP {response.status_code}",
                            body[:500],
                        )
                    async for raw_line in response.aiter_lines():
                        line = raw_line.strip()
                        if not line or line.startswith(":") or not line.startswith("data:"):
                            continue
                        payload = line[5:].strip()
                        if not payload:
                            continue
                        try:
                            event = json.loads(payload)
                        except json.JSONDecodeError:
                            continue
                        event_type = event.get("type")
                        if event_type == "progress":
                            step = str(event.get("step") or "step")
                            status = event.get("status")
                            if status not in ("running", "success", "error"):
                                status = "running"
                            yield tracker.event(step, title=step, status=status)
                        elif event_type == "sql":
                            stage = "correct" if event.get("stage") == "correct" else "generate"
                            yield EventStream.sql(str(event.get("content") or ""), stage)
                        elif event_type == "result":
                            rows = event.get("data")
                            yield EventStream.table(rows if isinstance(rows, list) else [])
                        elif event_type == "error":
                            yield EventStream.error("PLUGIN_ERROR", str(event.get("message") or "data-agent error"))
                            return
        except NexusApiError:
            raise
        except httpx.TimeoutException as exc:
            LOGGER.warning("data-agent timeout traceId=%s: %s", ctx.trace_id, exc)
            raise NexusApiError(NexusErrorCode.PLUGIN_TIMEOUT, "data-agent request timed out", str(exc)) from exc
        except httpx.HTTPError as exc:
            LOGGER.warning("data-agent unavailable traceId=%s: %s", ctx.trace_id, exc)
            raise NexusApiError(NexusErrorCode.PLUGIN_UNAVAILABLE, "data-agent unavailable", str(exc)) from exc

    return adapter.build_app()


app = create_app()