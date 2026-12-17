# mock-adapter（P0 契约验证用）

基于 `nexus-sdk-python` 的最小适配器，按统一事件协议输出 `meta → progress → text → done`。

## 运行

```bash
cd nexus-sdk-python && pip install -e .   # 或设置 PYTHONPATH
cd ..
NEXUS_PLUGIN_KEY=dev-plugin-key MOCK_DELAY_MS=20 \
  python -m uvicorn app:app --app-dir plugins/mock-adapter --port 8103
```

## 验证

```bash
# 401：缺 Plugin-Key
curl -i -X POST http://127.0.0.1:8103/ask -H 'Content-Type: application/json' -d '{"query":"hi"}'

# 200 SSE：meta -> progress -> text -> done
curl -N -X POST http://127.0.0.1:8103/ask \
  -H 'Content-Type: application/json' \
  -H 'X-Nexus-Plugin-Key: dev-plugin-key' \
  -H 'X-Nexus-Tenant-Id: 1' -H 'X-Nexus-User-Id: 1' \
  -H 'X-Nexus-Trace-Id: trace-demo' -H 'X-Nexus-Session-Id: sess-demo' \
  -d '{"query":"统计去年各地区销售总额"}'
```

环境变量：`NEXUS_PLUGIN_KEY`（必填，缺失时 fail-closed 返回 401）、`MOCK_DELAY_MS`（事件间隔，默认 50）。