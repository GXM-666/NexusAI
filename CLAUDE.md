# NexusAI — 项目说明（给 Claude Code）

## 项目是什么

NexusAI 是一个"平台底座 + 可插拔能力插件"的 AI 数据中台（数据处理 + 智慧问数 + 智慧问库）。
当前状态：**设计已完成并确认（2026-12-17），尚未开始编码**。设计文档在 `docs/`。

## 必读文档（动手前）

- `docs/README.md` — 文档索引与一页纸摘要
- `docs/01-设计方案.md` — 总体设计、决策记录 D1-D11
- `docs/02-插件契约规范.md` — manifest、统一对话事件协议、适配器、错误码
- `docs/03-现有项目接入说明.md` — 两个已有项目的真实接口/SSE/配置/适配器方案（**以此为准，不必重新探索两个仓库**）
- `docs/04-P0-P1任务清单.md` — 执行任务与验收标准
- `docs/05-提示词.md` — 新会话启动提示词

## 已确定的关键决策

- **技术路线方案 A**：平台底座 Java Spring Boot 3（多模块 gateway/iam/plugin-registry/catalog/model-gateway/audit/common，包名 `com.jarytech.nexus.*`）+ 门户 Vue 3 + TypeScript + Vite + Element Plus + Pinia + 插件适配器 Python FastAPI（`nexus-sdk-python`）。首版 Docker Compose，P4 演进 K8s。
- **已有项目零改造**（只读，不改业务代码）：
  - 智慧问数：`D:\1\PyStu\data-agent-study`（`data-agent/` + `data-agent-fronted/`）
  - 智慧问库：`D:\1\PyStu\shopkeeper_brain`
- **接入方式**：每个项目旁部署薄适配器；插件只在 `nexus-net` 内网可达，宿主只发布 8088（门户）与 8080（网关）。原项目、适配器、中间件不映射宿主端口。
- **统一对话事件协议**：`meta / progress / text / sql / table / chart / citation / log / done / error`（SSE）。门户按协议通用渲染，不做每插件一套前端。
- **模型网关 P1 必做**：OpenAI 兼容 + Anthropic 兼容入口；两项目 LLM 通过环境变量指向网关；密钥、路由、降级、限流、token 计量、调用日志统一。
- **会话**：问库 `session_id = tenant:user:platformSession`；问数无历史接口，由平台侧 `nexus_conversation/nexus_message` 存。
- **0→1 切片**：先 P0 契约与骨架，再 P1 最小闭环（模型网关 + 简版 IAM + 插件注册中心 + 门户/统一对话壳 + 两个适配器 + 治理钩子）；L1 算力层不建，留钩子；P2 数据与知识管理层、P3 最小编排、P4 算力与生态。

## 工作约定

- 编码遵守用户全局 CLAUDE.md 的 Java / SQL / Vue 规范（Java 4 空格、SLF4J、参数化查询；SQL 关键字大写、表名复数 snake_case、禁止 SELECT *；Vue `<script setup>`、组件 PascalCase、模板 kebab-case）。
- 设计或契约有变化时，先更新 `docs/` 对应文档，再改代码。
- 完成任务要有命令/测试证据，不要口头声称完成。
- 当前目录不是 git 仓库；如需要提交，先与用户确认。

## 参考

- `docs/deepseek给的方案` — 智能中台五层能力 + 横向治理 + 应用范式参考框架。