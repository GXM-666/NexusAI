# NexusAI

"平台底座 + 可插拔能力插件" 的 AI 数据中台。

- 平台底座：`nexus-core/`（Java 21 + Spring Boot 3，多 Maven 模块）
- 门户：`nexus-portal/`（Vue 3 + TypeScript + Vite + Element Plus + Pinia，P1 实现）
- 数据与知识层：`nexus-data/`（占位，P2 实现）
- 插件 SDK：`nexus-sdk-python/`（Python FastAPI 适配器工厂）
- 插件适配器：`plugins/askdata-adapter/`、`plugins/askkb-adapter/`、`plugins/mock-adapter/`
- 部署：`deploy/`（Docker Compose、MySQL 初始化脚本）
- 设计文档：`docs/`（先读 [docs/README.md](docs/README.md)）

## 目录结构

```text
nexus-core/                 Java Spring Boot 3 平台底座（Maven 多模块）
  nexus-common/             统一事件协议 DTO 与校验
  nexus-model-gateway/      模型网关（OpenAI 兼容入口）
nexus-portal/               门户（P1）
nexus-data/                 数据与知识层（P2 占位）
nexus-sdk-python/           适配器 SDK（manifest/事件/上下文/心跳/工厂）
plugins/
  askdata-adapter/          智慧问数适配器 manifest
  askkb-adapter/            智慧问库适配器 manifest
  mock-adapter/             P0 演示适配器
deploy/                     Docker Compose 与初始化脚本
docs/                       设计文档与 manifest JSON Schema
```

## 快速验证（P0）

### Python SDK / manifest

```bash
cd nexus-sdk-python
python -m pytest -q
python scripts/validate_manifest.py ../plugins/askdata-adapter/nexus-plugin.yaml ../plugins/askkb-adapter/nexus-plugin.yaml ../plugins/mock-adapter/nexus-plugin.yaml
```

### Java 平台

```bash
cd nexus-core
mvn -q test
```

### Mock 适配器（本地）

```bash
NEXUS_PLUGIN_KEY=dev-plugin-key python -m uvicorn app:app --app-dir plugins/mock-adapter --port 8103
curl -N -X POST http://127.0.0.1:8103/ask \
  -H 'Content-Type: application/json' \
  -H 'X-Nexus-Plugin-Key: dev-plugin-key' \
  -H 'X-Nexus-Tenant-Id: 1' -H 'X-Nexus-User-Id: 1' -H 'X-Nexus-Trace-Id: trace-1' -H 'X-Nexus-Session-Id: sess-1' \
  -d '{"query":"hello"}'
```

### Docker Compose

```bash
cd nexus-core && mvn -DskipTests package && cd ..
cd deploy
cp .env.example .env
docker compose up -d --build
```

详见 [deploy/README.md](deploy/README.md) 与 [docs/04-P0-P1任务清单.md](docs/04-P0-P1任务清单.md)。

## 编码规范

遵循团队 Java / SQL / Vue 规范（见用户全局 `CLAUDE.md`）；对 `data-agent` 与 `shopkeeper_brain` 只读不改。
## 新机器 / 继续开发

见 [docs/06-另一台电脑继续开发.md](docs/06-另一台电脑继续开发.md)。
