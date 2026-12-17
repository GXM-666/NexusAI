# portal nginx

`nexus-portal` 容器使用 Nginx 托管 Vue 构建产物，并把 `/api/`、`/llm/` 反向代理到 `nexus-gateway:8080`（关闭缓冲支持 SSE 流式）。
