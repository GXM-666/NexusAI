"""NexusAI mock adapter: emits meta -> progress/sql/table/text/citation/log -> done on POST /ask."""

from __future__ import annotations

import asyncio
import os
from pathlib import Path

from nexus_sdk import AskRequest, EventStream, NexusAdapter, NexusContext, StepTracker

MANIFEST_PATH = Path(__file__).resolve().parent / "nexus-plugin.yaml"
DEFAULT_DELAY_MS = int(os.environ.get("MOCK_DELAY_MS", "50"))

adapter = NexusAdapter(manifest_path=MANIFEST_PATH, plugin_key_env="NEXUS_PLUGIN_KEY")


def _delay_seconds(options: dict) -> float:
    delay_ms = options.get("delayMs", DEFAULT_DELAY_MS)
    try:
        return max(int(delay_ms), 0) / 1000.0
    except (TypeError, ValueError):
        return DEFAULT_DELAY_MS / 1000.0


@adapter.on_ask
async def handle_ask(request: AskRequest, ctx: NexusContext):
    delay = _delay_seconds(request.options)
    tracker = StepTracker()

    yield tracker.event("parse", title="解析问题", status="running")
    await asyncio.sleep(delay)
    yield tracker.event("parse", status="success")

    yield tracker.event("query", title="生成并执行 SQL", status="running")
    await asyncio.sleep(delay)
    yield EventStream.sql(
        "SELECT region, SUM(sales_amount) AS total_sales "
        "FROM dw_fund_sales WHERE stat_date >= '2025-01-01' GROUP BY region ORDER BY total_sales DESC",
        "generate",
        "mysql",
    )
    yield EventStream.table(
        [
            {"region": "华东", "total_sales": 128000.00},
            {"region": "华南", "total_sales": 96000.00},
        ],
        total=2,
        truncated=False,
    )
    yield EventStream.citation(
        "演示制度文档",
        "本示例用于演示引用卡片渲染。",
        doc_id="demo-doc",
        chunk_id="c-1",
        score=0.92,
    )
    yield EventStream.log("SQL 执行完成", detail="rows=2", node="execute_sql")
    tracker.update("query", status="success")
    yield EventStream.progress(tracker.payload.steps)

    yield tracker.event("answer", title="生成回答", status="running")
    await asyncio.sleep(delay)
    yield EventStream.text(f"这是演示插件对「{request.query}」的回答：华东地区销售总额领先。")
    tracker.update("answer", status="success")
    yield EventStream.progress(tracker.payload.steps)
    yield EventStream.done(elapsed_ms=int(delay * 3000))


app = adapter.build_app()