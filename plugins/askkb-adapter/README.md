# askkb-adapter（智慧问库适配器）

包装 `D:\1\PyStu\shopkeeper_brain`（只读，零改造），基于 `nexus-sdk-python`。

- 契约：`nexus-plugin.yaml`（`id: ask-kb`），平台入口 `POST /ask`（统一事件协议 SSE）
- 流程：`POST {SHOPKEEPER_QUERY_BASE_URL}/query`（`is_stream=true`，`session_id = tenant:user:platformSession`，`X-API-Key`）→ 取 `task_id` → `GET /stream/{task_id}`，翻译 `ready/progress/log/delta/final/error` 为统一事件
- `GET /health`：并发探测 import `/doc-types` 与 query `/history/health-check`；任一不可达返回 503 `status: DOWN`
- 会话命名空间：`NexusContext.mapped_session_id()` = `{tenantId}:{userId}:{platformSessionId}`

## 环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `NEXUS_PLUGIN_KEY` | - | 网关共享密钥 |
| `SHOPKEEPER_QUERY_BASE_URL` | `http://shopkeeper-query:8001` | 查询服务内网地址 |
| `SHOPKEEPER_IMPORT_BASE_URL` | `http://shopkeeper-import:8000` | 导入服务内网地址 |
| `SHOPKEEPER_API_KEY` | - | 原项目 `SECURITY_API_KEYS` 中的 key，由平台注入 |
| `SHOPKEEPER_TIMEOUT_SECONDS` | `300` | 上游超时 |

## 测试

```bash
cd plugins/askkb-adapter
PYTHONPATH=../../nexus-sdk-python python -m pytest -q
```