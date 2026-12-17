export interface UserInfo {
  id: number
  username: string
  nickname?: string
  tenantId: number
  roles: string[]
  permissions: string[]
}

export interface TokenResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresIn: number
  user: UserInfo
}

export interface MenuItem {
  pluginId: string
  title: string
  path: string
  icon?: string
  permission?: string
  iframeUrl?: string
}

export interface ChatPlugin {
  pluginId: string
  name: string
  description?: string
  version: string
  capabilities: string[]
  mountPath?: string
  render?: string
  menu: MenuItem[]
}

export interface PluginView {
  id: number
  pluginId: string
  name: string
  description?: string
  version: string
  type: string
  category: string
  status: string
  baseUrl: string
  healthUrl: string
  capabilities: string[]
  menu: MenuItem[]
}

export interface Conversation {
  id: number
  pluginId?: string
  title: string
  createdAt: string
  updatedAt: string
}

export interface ChatEvent {
  event: string
  data: Record<string, unknown>
}

export interface ProgressStep {
  key: string
  title: string
  status: 'running' | 'success' | 'error'
  elapsedMs?: number
}

export interface MessageView {
  id: number
  role: string
  content?: string
  events?: ChatEvent[]
  resultSummary?: unknown
  sqlText?: string
  elapsedMs?: number
  traceId?: string
  feedback?: string
  createdAt?: string
}

export interface UiMessage {
  id?: number
  role: 'user' | 'assistant'
  content: string
  events: ChatEvent[]
  streaming?: boolean
  elapsedMs?: number
  traceId?: string
  error?: string
  createdAt?: string
}

export interface ApiError {
  code: string
  message: string
  detail?: string
}