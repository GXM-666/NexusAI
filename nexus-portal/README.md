# nexus-portal

NexusAI 统一门户（Vue 3 + TypeScript + Vite + Element Plus + Pinia + Vue Router）。

## 页面

- `/login`：登录页（调用 `/api/v1/auth/login`，JWT 存本地并由 http 封装自动刷新）
- `/workbench`：工作台（可用插件、会话数、快捷入口）
- `/apps`：应用中心（按 `/api/v1/chat/plugins` 展示有权限的插件）
- `/chat` 与 `/apps/:pluginId`：统一对话壳
  - 插件切换、会话历史、新建会话
  - 按统一事件协议渲染 `progress / text / sql / table / citation / log / chart / error / done`
  - SQL 复制、表格 CSV 导出、错误提示与重试
  - 侧边菜单来自 `/api/v1/plugins/menus`（后端按权限裁剪）

## 开发与构建

```bash
npm install
npm run dev        # http://127.0.0.1:5173 ，/api 代理到网关 http://127.0.0.1:8080
npm run test       # SSE 解析单测（vitest）
npm run build      # 类型检查 + 产物 dist/
```

环境要求：Node 18+（已验证 Node 24）；`.npmrc` 使用 npmmirror 源。
