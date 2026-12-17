# askdata-adapter（智慧问数适配器）

包装 `D:\1\PyStu\data-agent-study`（只读，零改造），基于 `nexus-sdk-python`。

- 契约：`nexus-plugin.yaml`（`id: ask-data`），平台入口 `POST /ask`（统一事件协议 SSE）
- 上游：`POST {DATA_AGENT_BASE_URL}/api/query`，把原生无命名事件 `progress/sql/result/error` 翻译为统一事件；流结束补 `done`；异常映射 `PLUGIN_UNAVAILABLE / PLUGIN_TIMEOUT / PLUGIN_ERROR`
- `GET /health`：探测上游 `/docs`；不健康返回 503 + `status: DOWN`
- `GET /capabilities`：SDK 自动提供

## 环境变量

| 变量 | 默认 | 说明 |
|---|---|---|
| `NEXUS_PLUGIN_KEY` | - | 网关共享密钥（未配置 fail-closed 401） |
| `DATA_AGENT_BASE_URL` | `http://data-agent:8000` | 原项目内网地址 |
| `DATA_AGENT_TIMEOUT_SECONDS` | `120` | 上游超时 |

## 测试

```bash
cd plugins/askdata-adapter
PYTHONPATH=../../nexus-sdk-python python -m pytest -q
```