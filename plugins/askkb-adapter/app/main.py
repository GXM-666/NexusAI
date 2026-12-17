"""NexusAI ask-kb adapter: translates shopkeeper_brain two-stage SSE into the unified event protocol."""

from __future__ import annotations

import asyncio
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
)

LOGGER = logging.getLogger("nexus.askkb.adapter")

MANIFEST_PATH = Path(__file__).resolve().parents[1] / "nexus-plugin.yaml"


def _step(item, status: str) -> dict:
    if isinstance(item, dict):
        title = item.get("title") or item.get("node_cn") or item.get("node") or item.get("name") or str(item)
        key = str(item.get("node") or item.get("key") or title)
        return {"key": key, "title": str(title), "status": status}
    text = str(item)
    return {"key": text, "title": text, "status": status}


def create_app(
    query_base_url: str | None = None,
    import_base_url: str | None = None,
    api_key: str | None = None,
    timeout_seconds: float | None = None,
    plugin_key: str | None = None,
):
    query_base = (query_base_url or os.environ.get("SHOPKEEPER_QUERY_BASE_URL", "http://shopkeeper-query:8001")).rstrip("/")
    import_base = (import_base_url or os.environ.get("SHOPKEEPER_IMPORT_BASE_URL", "http://shopkeeper-import:8000")).rstrip("/")
    shopkeeper_key = api_key if api_key is not None else os.environ.get("SHOPKEEPER_API_KEY", "")
    timeout = float(timeout_seconds if timeout_seconds is not None else os.environ.get("SHOPKEEPER_TIMEOUT_SECONDS", "300"))

    def upstream_headers() -> dict[str, str]:
        return {"X-API-Key": shopkeeper_key} if shopkeeper_key else {}

    async def health() -> dict:
        async def probe(client: httpx.AsyncClient, url: str) -> bool:
            try:
                response = await client.get(url, headers=upstream_headers())
                return response.status_code < 500
            except Exception:  # noqa: BLE001
                return False

        async with httpx.AsyncClient(timeout=2.5, trust_env=False) as client:
            import_ok, query_ok = await asyncio.gather(
                probe(client, f"{import_base}/doc-types"),
                probe(client, f"{query_base}/history/health-check"),
            )
        return {
            "status": "UP" if (import_ok and query_ok) else "DOWN",
            "dependencies": {"import": "UP" if import_ok else "DOWN", "query": "UP" if query_ok else "DOWN"},
        }

    adapter = NexusAdapter(
        manifest_path=MANIFEST_PATH,
        plugin_key_env="NEXUS_PLUGIN_KEY",
        plugin_key=plugin_key,
        heartbeat_interval=15.0,
        health_provider=health,
    )

    @adapter.on_ask
    async def handle_ask(request: AskRequest, ctx: NexusContext):
        mapped_session = ctx.mapped_session_id()
        yield EventStream.meta(ctx.message_id, mapped_session, "ask-kb", ctx.trace_id)
        try:
            async with httpx.AsyncClient(timeout=httpx.Timeout(timeout, connect=5.0), trust_env=False) as client:
                submit = await client.post(
                    f"{query_base}/query",
                    headers=upstream_headers(),
                    json={"query": request.query, "session_id": mapped_session, "is_stream": True},
                )
                if submit.status_code >= 400:
                    raise NexusApiError(
                        NexusErrorCode.PLUGIN_ERROR,
                        f"shopkeeper query returned HTTP {submit.status_code}",
                        submit.text[:500],
                    )
                submit_body = submit.json()
                task_id = submit_body.get("task_id")
                if not task_id:
                    raise NexusApiError(NexusErrorCode.PLUGIN_ERROR, "shopkeeper query response missing task_id")

                delta_sent = False
                current_event: str | None = None
                data_lines: list[str] = []
                async with client.stream(
                    "GET", f"{query_base}/stream/{task_id}", headers=upstream_headers()
                ) as stream:
                    if stream.status_code >= 400:
                        body = (await stream.aread()).decode("utf-8", errors="replace")
                        raise NexusApiError(
                            NexusErrorCode.PLUGIN_ERROR,
                            f"shopkeeper stream returned HTTP {stream.status_code}",
                            body[:500],
                        )
                    async for raw_line in stream.aiter_lines():
                        line = raw_line.rstrip("\r")
                        if line.startswith("event:"):
                            current_event = line[6:].strip()
                            continue
                        if line.startswith("data:"):
                            data_lines.append(line[5:].strip())
                            continue
                        if line.strip() or not current_event:
                            continue
                        payload_text = "\n".join(data_lines)
                        data_lines = []
                        try:
                            payload = json.loads(payload_text) if payload_text else {}
                        except json.JSONDecodeError:
                            payload = {}
                        event_name, current_event = current_event, None
                        if not isinstance(payload, dict):
                            payload = {}
                        if event_name == "progress":
                            steps = [_step(item, "success") for item in (payload.get("done_list") or [])]
                            steps += [_step(item, "running") for item in (payload.get("running_list") or [])]
                            if steps:
                                yield EventStream.progress(steps)
                        elif event_name == "log":
                            node = payload.get("node")
                            title = str(payload.get("title") or "")
                            node_cn = payload.get("node_cn")
                            full_title = f"{node_cn}·{title}" if node_cn else title
                            if full_title:
                                yield EventStream.log(full_title, node=str(node) if node else None)
                        elif event_name == "delta":
                            delta = payload.get("delta")
                            if delta:
                                delta_sent = True
                                yield EventStream.text(str(delta))
                        elif event_name == "final":
                            answer = payload.get("answer")
                            if not delta_sent and answer:
                                yield EventStream.text(str(answer))
                        elif event_name in ("error", "task_error"):
                            yield EventStream.error(
                                "PLUGIN_ERROR", str(payload.get("message") or "shopkeeper error")
                            )
                            return
                        # ready 及其他事件忽略
        except NexusApiError:
            raise
        except httpx.TimeoutException as exc:
            LOGGER.warning("shopkeeper timeout traceId=%s: %s", ctx.trace_id, exc)
            raise NexusApiError(NexusErrorCode.PLUGIN_TIMEOUT, "shopkeeper request timed out", str(exc)) from exc
        except httpx.HTTPError as exc:
            LOGGER.warning("shopkeeper unavailable traceId=%s: %s", ctx.trace_id, exc)
            raise NexusApiError(NexusErrorCode.PLUGIN_UNAVAILABLE, "shopkeeper unavailable", str(exc)) from exc

    return adapter.build_app()


app = create_app()