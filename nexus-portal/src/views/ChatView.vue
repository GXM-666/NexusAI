<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { SseParser, parseChatEvent } from '@/utils/sse'
import { createConversation, fetchChatPlugins, fetchConversations, fetchMessages } from '@/api/chat'
import { HttpError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import type { ChatEvent, ChatPlugin, Conversation, MessageView, UiMessage } from '@/types'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const plugins = ref<ChatPlugin[]>([])
const selectedPluginId = ref('')
const conversations = ref<Conversation[]>([])
const currentConversationId = ref<number | null>(null)
const messages = ref<UiMessage[]>([])
const query = ref('')
const sending = ref(false)
const loadingPlugins = ref(true)
const loadingMessages = ref(false)
const errorMessage = ref('')
const lastFailedQuery = ref('')
const messagesContainer = ref<HTMLElement | null>(null)

onMounted(async () => {
  await loadPlugins()
})

watch(
  () => route.params.pluginId,
  async (pluginId) => {
    const incoming = typeof pluginId === 'string' ? pluginId : ''
    if (incoming && incoming !== selectedPluginId.value) {
      selectedPluginId.value = incoming
      await loadConversations()
    }
  }
)

async function loadPlugins(): Promise<void> {
  loadingPlugins.value = true
  errorMessage.value = ''
  try {
    plugins.value = await fetchChatPlugins()
    const routePlugin = typeof route.params.pluginId === 'string' ? route.params.pluginId : ''
    const matched = plugins.value.find((item) => item.pluginId === routePlugin)
    selectedPluginId.value = matched?.pluginId || plugins.value[0]?.pluginId || ''
    if (matched) {
      await loadConversations()
    } else if (selectedPluginId.value) {
      await router.replace({ name: 'plugin-chat', params: { pluginId: selectedPluginId.value } })
      await loadConversations()
    }
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载插件失败'
  } finally {
    loadingPlugins.value = false
  }
}

async function handlePluginChange(pluginId: string): Promise<void> {
  selectedPluginId.value = pluginId
  await router.replace({ name: 'plugin-chat', params: { pluginId } })
  await loadConversations()
}

async function loadConversations(): Promise<void> {
  currentConversationId.value = null
  messages.value = []
  errorMessage.value = ''
  if (!selectedPluginId.value) {
    conversations.value = []
    return
  }
  try {
    conversations.value = await fetchConversations(selectedPluginId.value)
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载会话列表失败'
  }
}

async function handleOpenConversation(conversation: Conversation): Promise<void> {
  currentConversationId.value = conversation.id
  errorMessage.value = ''
  loadingMessages.value = true
  try {
    const history = await fetchMessages(conversation.id)
    messages.value = history.map(toUiMessage)
    await scrollToBottom()
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载历史消息失败'
  } finally {
    loadingMessages.value = false
  }
}

function handleNewConversation(): void {
  currentConversationId.value = null
  messages.value = []
  query.value = ''
  errorMessage.value = ''
  lastFailedQuery.value = ''
}

function toUiMessage(item: MessageView): UiMessage {
  return {
    id: item.id,
    role: item.role === 'user' ? 'user' : 'assistant',
    content: item.content || '',
    events: Array.isArray(item.events) ? (item.events as unknown as ChatEvent[]) : [],
    elapsedMs: item.elapsedMs,
    traceId: item.traceId,
    createdAt: item.createdAt
  }
}

async function handleSend(): Promise<void> {
  const text = query.value.trim()
  if (!text || sending.value || !selectedPluginId.value) {
    return
  }
  await sendMessage(text)
}

async function handleRetry(): Promise<void> {
  if (!lastFailedQuery.value || sending.value) {
    return
  }
  const text = lastFailedQuery.value
  if (messages.value.length > 0 && messages.value[messages.value.length - 1].role === 'assistant') {
    messages.value.pop()
  }
  await sendMessage(text)
}

async function sendMessage(text: string): Promise<void> {
  sending.value = true
  errorMessage.value = ''
  lastFailedQuery.value = ''
  const pluginId = selectedPluginId.value

  try {
    let conversationId = currentConversationId.value
    if (conversationId === null) {
      const created = await createConversation(pluginId, text.slice(0, 50))
      conversationId = created.id
      currentConversationId.value = created.id
      conversations.value = [created, ...conversations.value]
    }

    messages.value.push({ role: 'user', content: text, events: [] })
    const assistant: UiMessage = { role: 'assistant', content: '', events: [], streaming: true }
    messages.value.push(assistant)
    query.value = ''
    await scrollToBottom()

    const response = await fetch('/api/v1/chat/stream', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${authStore.accessToken}`
      },
      body: JSON.stringify({ conversationId, pluginId, query: text })
    })
    if (!response.ok) {
      let message = `请求失败（HTTP ${response.status}）`
      try {
        const body = (await response.json()) as { code?: string; message?: string }
        message = body.code ? `${body.code}：${body.message || ''}` : body.message || message
      } catch {
        // 保留默认错误信息
      }
      throw new Error(message)
    }
    if (!response.body) {
      throw new Error('浏览器不支持流式响应')
    }

    const reader = response.body.getReader()
    const decoder = new TextDecoder('utf-8')
    const parser = new SseParser()
    const applyFrames = (frames: ReturnType<SseParser['feed']>): void => {
      for (const frame of frames) {
        const event = parseChatEvent(frame)
        if (!event) {
          continue
        }
        applyEvent(assistant, event)
      }
    }
    while (true) {
      const { value, done } = await reader.read()
      if (done) {
        break
      }
      applyFrames(parser.feed(decoder.decode(value, { stream: true })))
      await scrollToBottom()
    }
    applyFrames(parser.feed(decoder.decode()))
    applyFrames(parser.flush())
    assistant.streaming = false
    if (!assistant.events.some((item) => item.event === 'done' || item.event === 'error')) {
      assistant.error = '流式响应异常结束'
    }
    await refreshConversationList()
  } catch (error) {
    const failedAssistant = messages.value[messages.value.length - 1]
    if (failedAssistant && failedAssistant.role === 'assistant' && failedAssistant.streaming) {
      failedAssistant.streaming = false
      failedAssistant.error = error instanceof Error ? error.message : '请求失败'
    }
    errorMessage.value = error instanceof Error ? error.message : '请求失败'
    lastFailedQuery.value = text
    if (error instanceof HttpError && error.code === 'FORBIDDEN') {
      ElMessage.warning('当前账号无权使用该插件')
    }
  } finally {
    sending.value = false
    await scrollToBottom()
  }
}

function applyEvent(assistant: UiMessage, event: ChatEvent): void {
  assistant.events.push(event)
  if (event.event === 'text') {
    assistant.content += String(event.data.delta ?? '')
  } else if (event.event === 'meta') {
    assistant.traceId = String(event.data.traceId ?? '')
  } else if (event.event === 'done') {
    assistant.elapsedMs = typeof event.data.elapsedMs === 'number' ? event.data.elapsedMs : undefined
    assistant.streaming = false
  } else if (event.event === 'error') {
    assistant.streaming = false
  }
}

async function refreshConversationList(): Promise<void> {
  if (!selectedPluginId.value) {
    return
  }
  try {
    conversations.value = await fetchConversations(selectedPluginId.value)
  } catch {
    // 列表刷新失败不阻断对话
  }
}

async function scrollToBottom(): Promise<void> {
  await nextTick()
  if (messagesContainer.value) {
    messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight
  }
}
</script>

<template>
  <div class="chat-page">
    <aside class="chat-sidebar page-card">
      <el-button type="primary" class="new-button" @click="handleNewConversation">
        <el-icon><Plus /></el-icon>
        新建会话
      </el-button>
      <div class="sidebar-title">会话历史</div>
      <div v-if="conversations.length === 0" class="muted sidebar-empty">暂无会话</div>
      <div
        v-for="conversation in conversations"
        :key="conversation.id"
        class="conversation-item"
        :class="{ active: conversation.id === currentConversationId }"
        @click="handleOpenConversation(conversation)"
      >
        <div class="conversation-title">{{ conversation.title || '新会话' }}</div>
        <div class="muted conversation-time">{{ (conversation.updatedAt || '').replace('T', ' ').slice(0, 16) }}</div>
      </div>
    </aside>

    <section class="chat-main page-card">
      <div class="chat-toolbar">
        <div class="toolbar-left">
          <span class="toolbar-label">插件</span>
          <el-select
            :model-value="selectedPluginId"
            placeholder="选择插件"
            :loading="loadingPlugins"
            style="width: 220px"
            @change="handlePluginChange"
          >
            <el-option
              v-for="plugin in plugins"
              :key="plugin.pluginId"
              :label="plugin.name"
              :value="plugin.pluginId"
            />
          </el-select>
          <span v-if="plugins.length === 0 && !loadingPlugins" class="muted">暂无可用插件</span>
        </div>
      </div>

      <el-alert
        v-if="errorMessage"
        :title="errorMessage"
        type="error"
        show-icon
        :closable="false"
        class="chat-error"
      >
        <template #default>
          <el-button v-if="lastFailedQuery" size="small" type="danger" plain @click="handleRetry">重试</el-button>
        </template>
      </el-alert>

      <div ref="messagesContainer" class="messages-area">
        <div v-if="loadingMessages" class="muted empty-hint">加载历史消息中...</div>
        <el-empty v-else-if="messages.length === 0" description="选择插件并输入问题开始对话" />
        <ChatMessageItem v-for="(item, index) in messages" :key="index" :message="item" />
      </div>

      <div class="composer">
        <el-input
          v-model="query"
          type="textarea"
          :rows="2"
          resize="none"
          placeholder="输入问题，Enter 发送，Shift+Enter 换行"
          :disabled="sending || !selectedPluginId"
          @keydown.enter.exact.prevent="handleSend"
        />
        <el-button type="primary" :loading="sending" :disabled="!query.trim() || !selectedPluginId" @click="handleSend">
          发送
        </el-button>
      </div>
    </section>
  </div>
</template>

<style scoped>
.chat-page {
  display: flex;
  gap: 16px;
  height: calc(100vh - 100px);
  min-height: 520px;
}

.chat-sidebar {
  width: 240px;
  flex-shrink: 0;
  padding: 14px;
  overflow-y: auto;
}

.new-button {
  width: 100%;
}

.sidebar-title {
  margin: 16px 0 8px;
  font-size: 12px;
  color: var(--nexus-muted);
}

.sidebar-empty {
  font-size: 13px;
}

.conversation-item {
  padding: 10px;
  border-radius: 8px;
  cursor: pointer;
  border: 1px solid transparent;
}

.conversation-item:hover {
  background: #f8fafc;
}

.conversation-item.active {
  background: #eef2ff;
  border-color: #c7d2fe;
}

.conversation-title {
  font-size: 13px;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.conversation-time {
  font-size: 11px;
  margin-top: 4px;
}

.chat-main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  padding: 16px;
}

.chat-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 12px;
  border-bottom: 1px solid var(--nexus-border);
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.toolbar-label {
  font-size: 13px;
  color: var(--nexus-muted);
}

.chat-error {
  margin-top: 10px;
}

.messages-area {
  flex: 1;
  overflow-y: auto;
  padding: 16px 4px;
}

.empty-hint {
  padding: 20px;
  text-align: center;
}

.composer {
  display: flex;
  gap: 10px;
  align-items: flex-end;
  padding-top: 12px;
  border-top: 1px solid var(--nexus-border);
}
</style>