<script setup lang="ts">
import { computed } from 'vue'
import { ElMessage } from 'element-plus'
import type { ProgressStep, UiMessage } from '@/types'

interface SqlData {
  sql: string
  stage?: string
  dialect?: string
}

interface TableData {
  columns: string[]
  rows: Record<string, unknown>[]
  total?: number
  truncated?: boolean
}

interface CitationData {
  title: string
  snippet: string
  docId?: string
  chunkId?: string
  score?: number
}

interface LogData {
  title: string
  detail?: string
  node?: string
}

interface ErrorData {
  code?: string
  message?: string
  detail?: string
}

interface DoneData {
  elapsedMs?: number
  usage?: { promptTokens?: number; completionTokens?: number }
}

const props = defineProps<{ message: UiMessage }>()

const progressSteps = computed<ProgressStep[]>(() => {
  for (let index = props.message.events.length - 1; index >= 0; index -= 1) {
    const event = props.message.events[index]
    if (event.event === 'progress') {
      return (event.data.steps as ProgressStep[]) ?? []
    }
  }
  return []
})

const sqlEvents = computed(() =>
  props.message.events
    .filter((item) => item.event === 'sql')
    .map((item) => item.data as unknown as SqlData)
    .filter((item) => typeof item.sql === 'string')
)

const tableEvents = computed(() =>
  props.message.events
    .filter((item) => item.event === 'table')
    .map((item) => item.data as unknown as TableData)
    .filter((item) => Array.isArray(item.columns) && Array.isArray(item.rows))
)

const citationEvents = computed(() =>
  props.message.events
    .filter((item) => item.event === 'citation')
    .map((item) => item.data as unknown as CitationData)
)

const logEvents = computed(() =>
  props.message.events
    .filter((item) => item.event === 'log')
    .map((item) => item.data as unknown as LogData)
)

const chartEvents = computed(() => props.message.events.filter((item) => item.event === 'chart'))

const errorEvents = computed(() =>
  props.message.events
    .filter((item) => item.event === 'error')
    .map((item) => item.data as unknown as ErrorData)
)

const doneEvent = computed<DoneData | null>(() => {
  for (let index = props.message.events.length - 1; index >= 0; index -= 1) {
    const event = props.message.events[index]
    if (event.event === 'done') {
      return event.data as unknown as DoneData
    }
  }
  return null
})

const metaTraceId = computed(() => {
  const meta = props.message.events.find((item) => item.event === 'meta')
  return meta ? String(meta.data.traceId ?? '') : ''
})

const displayTraceId = computed(() => props.message.traceId || metaTraceId.value)

function stepTagType(status: string): 'success' | 'danger' | 'info' {
  if (status === 'success') {
    return 'success'
  }
  if (status === 'error') {
    return 'danger'
  }
  return 'info'
}

function stepLabel(status: string): string {
  if (status === 'success') {
    return '完成'
  }
  if (status === 'error') {
    return '失败'
  }
  return '进行中'
}

function cellText(value: unknown): string {
  if (value === null || value === undefined) {
    return ''
  }
  if (typeof value === 'object') {
    return JSON.stringify(value)
  }
  return String(value)
}

function handleCopySql(sql: string): void {
  if (!navigator.clipboard) {
    ElMessage.warning('当前环境不支持剪贴板')
    return
  }
  navigator.clipboard
    .writeText(sql)
    .then(() => ElMessage.success('SQL 已复制'))
    .catch(() => ElMessage.warning('复制失败'))
}

function handleExportCsv(table: TableData, index: number): void {
  const escapeCell = (value: unknown): string => {
    const text = cellText(value)
    return /[",\n]/.test(text) ? `"${text.replace(/"/g, '""')}"` : text
  }
  const lines = [table.columns.map(escapeCell).join(',')]
  for (const row of table.rows) {
    lines.push(table.columns.map((column) => escapeCell(row[column])).join(','))
  }
  const blob = new Blob([`﻿${lines.join('\n')}`], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `nexus-table-${index + 1}.csv`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}
</script>

<template>
  <div v-if="message.role === 'user'" class="msg-row msg-user">
    <div class="user-bubble">{{ message.content }}</div>
  </div>

  <div v-else class="msg-row msg-assistant">
    <div class="assistant-card">
      <div class="assistant-header">
        <span class="assistant-name">NexusAI 助手</span>
        <el-tag v-if="message.streaming" size="small" type="info">生成中...</el-tag>
        <span v-if="displayTraceId" class="trace-id muted">trace: {{ displayTraceId }}</span>
      </div>

      <div v-if="progressSteps.length > 0" class="progress-block">
        <div v-for="step in progressSteps" :key="step.key" class="progress-step">
          <div class="progress-step-title">
            <span>{{ step.title }}</span>
            <el-tag size="small" :type="stepTagType(step.status)">{{ stepLabel(step.status) }}</el-tag>
            <span v-if="step.elapsedMs !== undefined" class="muted step-elapsed">{{ step.elapsedMs }}ms</span>
          </div>
        </div>
      </div>

      <div v-if="message.content" class="answer-text">{{ message.content }}</div>
      <div v-else-if="message.streaming" class="muted answer-placeholder">正在思考...</div>

      <div v-for="(sqlItem, index) in sqlEvents" :key="`sql-${index}`" class="event-block">
        <div class="event-block-header">
          <span class="event-block-title">SQL · {{ sqlItem.stage || 'generate' }}<template v-if="sqlItem.dialect"> · {{ sqlItem.dialect }}</template></span>
          <el-button size="small" link type="primary" @click="handleCopySql(sqlItem.sql)">复制</el-button>
        </div>
        <pre class="sql-code"><code>{{ sqlItem.sql }}</code></pre>
      </div>

      <div v-for="(table, index) in tableEvents" :key="`table-${index}`" class="event-block">
        <div class="event-block-header">
          <span class="event-block-title">查询结果（{{ table.rows.length }} 行<template v-if="table.total !== undefined"> / 共 {{ table.total }} 行</template><template v-if="table.truncated">，已截断</template>）</span>
          <el-button size="small" link type="primary" @click="handleExportCsv(table, index)">导出 CSV</el-button>
        </div>
        <el-table :data="table.rows" border size="small" max-height="320">
          <el-table-column
            v-for="column in table.columns"
            :key="column"
            :prop="column"
            :label="column"
            min-width="120"
          >
            <template #default="scope">{{ cellText(scope.row[column]) }}</template>
          </el-table-column>
        </el-table>
      </div>

      <div v-for="(citation, index) in citationEvents" :key="`citation-${index}`" class="citation-card">
        <div class="citation-title">{{ citation.title }}</div>
        <div class="citation-snippet">{{ citation.snippet }}</div>
        <div class="citation-meta muted">
          <span v-if="citation.docId">文档：{{ citation.docId }}</span>
          <span v-if="citation.chunkId">切片：{{ citation.chunkId }}</span>
          <span v-if="citation.score !== undefined">相关度：{{ citation.score }}</span>
        </div>
      </div>

      <div v-for="(logItem, index) in logEvents" :key="`log-${index}`" class="log-block">
        <el-collapse>
          <el-collapse-item :title="`执行日志 · ${logItem.title}`" :name="`log-${index}`">
            <div class="muted"><template v-if="logItem.node">节点：{{ logItem.node }}　</template>{{ logItem.detail || '无详情' }}</div>
          </el-collapse-item>
        </el-collapse>
      </div>

      <div v-for="(chart, index) in chartEvents" :key="`chart-${index}`" class="event-block">
        <div class="event-block-title">图表（{{ chart.data.type }}）</div>
        <div class="muted chart-placeholder">图表渲染预留（ECharts option 已接收）</div>
      </div>

      <el-alert
        v-for="(err, index) in errorEvents"
        :key="`err-${index}`"
        :title="`${err.code || 'PLUGIN_ERROR'}：${err.message || '执行失败'}`"
        :description="err.detail"
        type="error"
        show-icon
        :closable="false"
        class="error-block"
      />
      <el-alert
        v-if="message.error && errorEvents.length === 0"
        :title="message.error"
        type="error"
        show-icon
        :closable="false"
        class="error-block"
      />

      <div v-if="doneEvent || message.elapsedMs" class="assistant-footer muted">
        <span v-if="(doneEvent?.elapsedMs ?? message.elapsedMs) !== undefined">耗时 {{ doneEvent?.elapsedMs ?? message.elapsedMs }} ms</span>
        <span v-if="doneEvent?.usage">
          tokens：{{ doneEvent.usage.promptTokens ?? '-' }} / {{ doneEvent.usage.completionTokens ?? '-' }}
        </span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.msg-row {
  display: flex;
  margin-bottom: 16px;
}

.msg-user {
  justify-content: flex-end;
}

.user-bubble {
  max-width: 78%;
  background: var(--nexus-primary);
  color: #ffffff;
  padding: 10px 14px;
  border-radius: 12px 12px 2px 12px;
  white-space: pre-wrap;
  line-height: 1.6;
  word-break: break-word;
}

.msg-assistant {
  justify-content: flex-start;
}

.assistant-card {
  width: 100%;
  max-width: 920px;
  background: #ffffff;
  border: 1px solid var(--nexus-border);
  border-radius: 12px;
  padding: 14px 16px;
}

.assistant-header {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}

.assistant-name {
  font-weight: 600;
  font-size: 14px;
}

.trace-id {
  margin-left: auto;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.progress-block {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 12px;
  padding: 10px 12px;
  background: #f8fafc;
  border-radius: 8px;
}

.progress-step-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.step-elapsed {
  font-size: 12px;
}

.answer-text {
  white-space: pre-wrap;
  line-height: 1.7;
  font-size: 14px;
  word-break: break-word;
}

.answer-placeholder {
  font-size: 13px;
}

.event-block {
  margin-top: 12px;
}

.event-block-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.event-block-title {
  font-size: 13px;
  font-weight: 600;
}

.sql-code {
  margin: 0;
  padding: 12px;
  background: #0f172a;
  color: #e2e8f0;
  border-radius: 8px;
  overflow-x: auto;
  font-size: 13px;
  line-height: 1.6;
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.citation-card {
  margin-top: 10px;
  padding: 10px 12px;
  border-left: 3px solid var(--nexus-primary);
  background: #f8fafc;
  border-radius: 0 8px 8px 0;
}

.citation-title {
  font-weight: 600;
  font-size: 13px;
}

.citation-snippet {
  margin-top: 4px;
  font-size: 13px;
  line-height: 1.6;
}

.citation-meta {
  margin-top: 6px;
  font-size: 12px;
  display: flex;
  gap: 12px;
}

.log-block {
  margin-top: 10px;
}

.chart-placeholder {
  padding: 12px;
  border: 1px dashed var(--nexus-border);
  border-radius: 8px;
  font-size: 13px;
}

.error-block {
  margin-top: 10px;
}

.assistant-footer {
  margin-top: 10px;
  font-size: 12px;
  display: flex;
  gap: 16px;
}
</style>