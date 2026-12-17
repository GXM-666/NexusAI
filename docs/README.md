# NexusAI 文档索引

> 项目：NexusAI —— "平台底座 + 可插拔能力插件"的 AI 数据中台
> 状态：**P0 已完成；P1 T1.1–T1.6 已完成，T1.7/T1.8 进行中（Docker 全栈核心已跑通，shopkeeper 镜像构建中）**
> 技术路线：**方案 A** —— Java Spring Boot 3 平台底座 + Vue 3 门户 + Python 插件原样独立部署（薄适配器接入）

## 文档列表

| 文档 | 内容 | 何时读 |
|---|---|---|
| [01-设计方案.md](01-设计方案.md) | 定位/目标、五层能力框架映射、关键决策 D1-D11、总体架构、各层设计、数据模型、接口概览、部署拓扑、路线图、安全、风险与待确认项 | 了解全貌、做决策 |
| [02-插件契约规范.md](02-插件契约规范.md) | `nexus-plugin.yaml` 字段与示例、统一对话事件协议、两项目原生 SSE 映射、上下文透传/鉴权、错误码、生命周期、SDK 设计、接入检查清单 | 写适配器/注册中心/门户对话组件 |
| [03-现有项目接入说明.md](03-现有项目接入说明.md) | 智慧问数 `data-agent`、智慧问库 `shopkeeper_brain` 的真实接口/SSE/配置/评测资产/缺口、适配器与模型网关接管方案、端口规划 | 接入开发前必读（无需重新读两个仓库） |
| [04-P0-P1任务清单.md](04-P0-P1任务清单.md) | P0（3~5 天）与 P1（约 2 周）可执行任务、交付物、验收标准、端到端测试用例；P2-P4 概要 | 执行时逐项勾选 |
| [06-另一台电脑继续开发.md](06-另一台电脑继续开发.md) | 新电脑拉取后的配置、启动、验收与继续开发方式 | 换机器/新成员接入 |
| [05-提示词.md](05-提示词.md) | 新会话启动提示词（重开窗口粘贴用）+ 方案/PRD 生成提示词 | 重开会话时 |
| [deepseek给的方案](deepseek给的方案) | 参考框架：智能中台五层能力底座 + 横向治理 + 应用范式 | 背景资料 |

## 一页纸摘要

- **定位**：平台提供身份、模型网关、元数据/知识资产、插件治理、审计运营；问数/问库/未来项目作为独立部署的插件接入，统一门户。
- **两个现有项目**（Python/FastAPI，只读不改）：
  - 智慧问数：`D:\1\PyStu\data-agent-study`（`POST /api/query` → SSE `data: {type: progress|sql|result|error}`，无鉴权无会话，LLM 用 Anthropic 兼容 DashScope）
  - 智慧问库：`D:\1\PyStu\shopkeeper_brain`（导入 :8000 / 查询 :8001，`POST /query` → `task_id` → `GET /stream/{task_id}` SSE 具名事件，`X-API-Key`，Mongo 历史无用户归属，LLM 用 OpenAI 兼容中转站）
- **核心机制**：插件 manifest + 薄适配器（Python，`nexus-sdk-python`）+ 统一对话事件协议（`meta/progress/text/sql/table/citation/log/done/error`）+ 模型网关（OpenAI/Anthropic 兼容，P1 接管两项目 LLM）+ 会话命名空间 `tenant:user:session`。
- **0→1 切片**：P1 = 模型网关 + 简版 IAM + 插件注册中心 + Vue3 门户/统一对话壳 + 两个适配器 + 治理钩子（JWT、traceId、审计、限流、内网隔离）。L1 算力层不做，留钩子。
- **部署**：Docker Compose 单机，宿主只发布 8088（门户）与 8080（网关）；插件/原项目/中间件只在 `nexus-net` 内网。

## 新会话怎么用

1. 在新的 Claude Code 会话中打开 `D:\1\AI\NexusAI`。
2. 粘贴 [05-提示词.md](05-提示词.md) §1 的启动提示词，并填写本次要做的任务（如"执行 P0 的 T0.1~T0.4"）。
3. 执行时遵循 [04-P0-P1任务清单.md](04-P0-P1任务清单.md)；设计变更先改 `docs/`。