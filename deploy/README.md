# deploy（NexusAI 可移植 Docker Compose）

## 启动（任意已安装 Docker 的机器）

```bash
cd deploy
cp .env.example .env    # 按需修改数据库密码、JWT 密钥、模型上游、SHOPKEEPER_API_KEY
# 可选：把 bge-m3 / bge-reranker-v2-m3 放到 deploy/models/（见 models/README.md）
docker compose up -d --build
```

- 对外只发布 `8088`（门户）与 `8080`（网关），其余服务均在 `nexus-net` 内网。
- `data-agent` 暂不构建，`nexus-askdata-adapter` 位于 `askdata` profile；后续按同一契约补齐 `data-agent` 服务。
- shopkeeper_brain 为独立仓库（默认 `SHOPKEEPER_SRC_DIR=https://github.com/GXM-666/shopkeeper_brain.git#main`，本地开发可在 `.env` 改为 `../../PyStu/shopkeeper_brain`），其仓库根提供 `Dockerfile`/`requirements.txt`；`shopkeeper-import` / `shopkeeper-query` 使用同一镜像 `nexus-shopkeeper`；环境模板见 `deploy/shopkeeper.env.example`（复制为 `deploy/shopkeeper.env` 可选覆盖）；LLM 通过环境变量统一切到 `http://nexus-gateway:8080/llm/v1`；BGE 模型从 `NEXUS_MODELS_DIR`（默认 `./models`）只读挂载到 `/models`。
- 公开镜像：`mysql:8.0.30`、`redis:7.0.10`、`python:3.12-slim`、`eclipse-temurin:21-jre-alpine`、`maven:3.9-eclipse-temurin-21`、`node:22-alpine`、`nginx:1.27-alpine`、`quay.io/coreos/etcd:v3.5.25`、`bitnami/minio:latest`、`milvusdb/milvus:v2.5.5`、`neo4j:5.26-community`、`mongo:7.0`。

## 验证

```bash
cd ..
bash scripts/smoke.sh          # 门户→登录→插件→mock 对话→审计→模型统计
```

- 门户：http://127.0.0.1:8088（默认管理员 admin / admin123）
- 网关：http://127.0.0.1:8080
- 模型上游默认使用 compose 内 `mock-openai-upstream`；接真实模型改 `.env` 的 `UPSTREAM_BASE_URL/UPSTREAM_API_KEY/UPSTREAM_MODEL`（以及可选 `FALLBACK_*`）。

## 停止

```bash
docker compose down          # 保留数据卷
docker compose down -v       # 删除数据卷
```
