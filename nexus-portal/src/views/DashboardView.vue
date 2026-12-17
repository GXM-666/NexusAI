<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { apiFetch } from '@/api/http'

interface ModelStatRow {
  model: string
  calls: number
  successRate: number
  avgLatencyMs: number
  promptTokens: number
  completionTokens: number
}

interface DailyTrendRow {
  date: string
  calls: number
  errors: number
  promptTokens: number
  completionTokens: number
}

interface ModelCallStats {
  totalCalls: number
  successCount: number
  errorCount: number
  successRate: number
  avgLatencyMs: number
  p95LatencyMs: number
  promptTokens: number
  completionTokens: number
  byModel: ModelStatRow[]
  dailyTrend: DailyTrendRow[]
}

const stats = ref<ModelCallStats | null>(null)
const loading = ref(true)
const errorMessage = ref('')
const days = ref(7)

async function loadStats(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    stats.value = await apiFetch<ModelCallStats>(`/api/v1/model-calls/stats?days=${days.value}`)
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载运营看板失败'
  } finally {
    loading.value = false
  }
}

onMounted(loadStats)
</script>

<template>
  <div class="dashboard">
    <div class="page-card dashboard-header">
      <div>
        <h2>运营看板</h2>
        <p class="muted">模型调用量、成功率、P95 时延与 token 消耗</p>
      </div>
      <div class="dashboard-actions">
        <el-select v-model="days" style="width: 120px" @change="loadStats">
          <el-option :value="1" label="近 1 天" />
          <el-option :value="7" label="近 7 天" />
          <el-option :value="30" label="近 30 天" />
        </el-select>
        <el-button :loading="loading" @click="loadStats">刷新</el-button>
      </div>
    </div>

    <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" />

    <div v-if="stats" class="stat-grid">
      <div class="page-card stat-card">
        <div class="stat-label">调用总量</div>
        <div class="stat-value">{{ stats.totalCalls }}</div>
      </div>
      <div class="page-card stat-card">
        <div class="stat-label">成功率</div>
        <div class="stat-value">{{ (stats.successRate * 100).toFixed(1) }}%</div>
      </div>
      <div class="page-card stat-card">
        <div class="stat-label">P95 时延</div>
        <div class="stat-value">{{ stats.p95LatencyMs }} ms</div>
      </div>
      <div class="page-card stat-card">
        <div class="stat-label">Token（入 / 出）</div>
        <div class="stat-value stat-value-small">{{ stats.promptTokens }} / {{ stats.completionTokens }}</div>
      </div>
    </div>

    <div v-if="stats" class="page-card">
      <h3>按模型统计</h3>
      <el-table :data="stats.byModel" border size="small">
        <el-table-column prop="model" label="模型" min-width="180" />
        <el-table-column prop="calls" label="调用数" width="100" />
        <el-table-column label="成功率" width="110">
          <template #default="scope">{{ (scope.row.successRate * 100).toFixed(1) }}%</template>
        </el-table-column>
        <el-table-column prop="avgLatencyMs" label="平均时延(ms)" width="140" />
        <el-table-column prop="promptTokens" label="输入 tokens" width="130" />
        <el-table-column prop="completionTokens" label="输出 tokens" width="130" />
      </el-table>
    </div>

    <div v-if="stats" class="page-card">
      <h3>每日趋势</h3>
      <el-table :data="stats.dailyTrend" border size="small">
        <el-table-column prop="date" label="日期" width="140" />
        <el-table-column prop="calls" label="调用数" width="100" />
        <el-table-column prop="errors" label="失败数" width="100" />
        <el-table-column prop="promptTokens" label="输入 tokens" />
        <el-table-column prop="completionTokens" label="输出 tokens" />
      </el-table>
    </div>
  </div>
</template>

<style scoped>
.dashboard {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.dashboard-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.dashboard-header h2 {
  margin: 0 0 6px;
}

.dashboard-header p {
  margin: 0;
}

.dashboard-actions {
  display: flex;
  gap: 10px;
}

.page-card h3 {
  margin: 0 0 12px;
  font-size: 15px;
}
</style>