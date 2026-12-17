import { apiFetch, apiPost } from '@/api/http'
import type { ChatPlugin, Conversation, MessageView, PluginView } from '@/types'

export function fetchChatPlugins(): Promise<ChatPlugin[]> {
  return apiFetch<ChatPlugin[]>('/api/v1/chat/plugins')
}

export function fetchAdminPlugins(): Promise<PluginView[]> {
  return apiFetch<PluginView[]>('/api/v1/plugins')
}

export function fetchConversations(pluginId?: string): Promise<Conversation[]> {
  const query = pluginId ? `?pluginId=${encodeURIComponent(pluginId)}` : ''
  return apiFetch<Conversation[]>(`/api/v1/chat/conversations${query}`)
}

export function createConversation(pluginId: string, title?: string): Promise<Conversation> {
  return apiPost<Conversation>('/api/v1/chat/conversations', { pluginId, title })
}

export function fetchMessages(conversationId: number): Promise<MessageView[]> {
  return apiFetch<MessageView[]>(`/api/v1/chat/conversations/${conversationId}/messages`)
}

export function sendFeedback(messageId: number, feedback: 'up' | 'down', comment?: string): Promise<MessageView> {
  return apiPost<MessageView>(`/api/v1/chat/messages/${messageId}/feedback`, { feedback, comment })
}