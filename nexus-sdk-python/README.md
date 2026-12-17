# nexus-sdk-python

NexusAI 插件适配器 Python SDK（P0 最小版，FastAPI 应用工厂）。

## 模块

| 模块 | 职责 |
|---|---|
| `nexus_sdk.manifest` | 加载 `nexus-plugin.yaml`，按 `docs/schema/nexus-plugin.schema.json` 校验并转为 typed `PluginManifest` |
| `nexus_sdk.events` | 统一事件协议 Pydantic 模型、`EventStream` 构造器、`StepTracker`、`validate_event_sequence` |
| `nexus_sdk.sse` | SSE 编码（`encode_sse`）、单帧/整段/增量解码（`decode_event` / `decode_sse` / `SSEDecoder`）、心跳常量 |
| `nexus_sdk.context` | 解析 `X-Nexus-*` 头为 `NexusContext`；常量时间校验 `X-Nexus-Plugin-Key`（未配置密钥 fail-closed） |
| `nexus_sdk.errors` | 平台统一错误码 `NexusErrorCode`、HTTP 映射、`NexusApiError` |
| `nexus_sdk.adapter` | `NexusAdapter` 工厂：`/health`、`/capabilities`、`/ask`，SSE 心跳，自动补 `meta`/`done` 与异常转 `error` |

## 最小示例

```python
from pathlib import Path
from nexus_sdk import AskRequest, EventStream, NexusAdapter, NexusContext

adapter = NexusAdapter(manifest_path=Path(__file__).parent / "nexus-plugin.yaml")

@adapter.on_ask
async def handle_ask(request: AskRequest, ctx: NexusContext):
    yield EventStream.progress([{"key": "step-1", "title": "处理中", "status": "running"}])
    yield EventStream.text(f"回答：{request.query}")
    yield EventStream.done()

app = adapter.build_app()
```

完整示例见 `plugins/mock-adapter/`。

## 测试与校验

```bash
cd nexus-sdk-python
python -m pytest -q
python scripts/validate_manifest.py ../plugins/askdata-adapter/nexus-plugin.yaml \
  ../plugins/askkb-adapter/nexus-plugin.yaml ../plugins/mock-adapter/nexus-plugin.yaml
```

## 环境变量

| 变量 | 说明 |
|---|---|
| `NEXUS_PLUGIN_KEY` | 适配器校验的 `X-Nexus-Plugin-Key`；未设置时 `/ask` 一律 401（fail-closed） |
| `NEXUS_PLUGIN_SCHEMA` | 可选，覆盖 manifest JSON Schema 路径；容器内已设置为 `/app/docs/schema/nexus-plugin.schema.json` |