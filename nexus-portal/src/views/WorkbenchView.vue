<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchChatPlugins, fetchConversations } from '@/api/chat'
import type { ChatPlugin } from '@/types'

const router = useRouter()
const plugins = ref<ChatPlugin[]>([])
const conversationCount = ref(0)
const loading = ref(true)
const errorMessage = ref('')

onMounted(async () => {
  try {
    const [pluginList, conversations] = await Promise.all([fetchChatPlugins(), fetchConversations()])
    plugins.value = pluginList
    conversationCount.value = conversations.length
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载工作台数据失败'
  } finally {
    loading.value = false
  }
})

function handleOpenPlugin(pluginId: string): void {
  router.push({ name: 'plugin-chat', params: { pluginId } })
}
</script>

<template>
  <div class="workbench">
    <div class="page-card welcome-card">
      <div>
        <h2>欢迎使用 NexusAI</h2>
        <p class="muted">统一身份、模型网关、插件治理与统一对话入口。</p>
      </div>
      <el-button type="primary" @click="router.push('/chat')">
        <el-icon><ChatDotRound /></el-icon>
        开始对话
      </el-button>
    </div>

    <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" />

    <div class="stat-grid">
      <div class="page-card stat-card">
        <div class="stat-label">可用对话插件</div>
        <div class="stat-value">{{ plugins.length }}</div>
      </div>
      <div class="page-card stat-card">
        <div class="stat-label">我的会话数</div>
        <div class="stat-value">{{ conversationCount }}</div>
      </div>
      <div class="page-card stat-card">
        <div class="stat-label">当前用户</div>
        <div class="stat-value stat-value-small">{{ plugins.length > 0 ? '已就绪' : '待配置' }}</div>
      </div>
    </div>

    <div class="page-card">
      <div class="section-header">
        <h3>能力插件</h3>
        <span class="muted">按 manifest 菜单与权限展示</span>
      </div>
      <div v-if="loading" class="muted">加载中...</div>
      <el-empty v-else-if="plugins.length === 0" description="暂无可用插件（管理员启用插件并分配权限后可见）" />
      <div v-else class="plugin-grid">
        <div v-for="plugin in plugins" :key="plugin.pluginId" class="plugin-card" @click="handleOpenPlugin(plugin.pluginId)">
          <div class="plugin-title-row">
            <span class="plugin-name">{{ plugin.name }}</span>
            <el-tag size="small" type="success">v{{ plugin.version }}</el-tag>
          </div>
          <p class="muted plugin-desc">{{ plugin.description || '暂无描述' }}</p>
          <div class="plugin-tags">
            <el-tag v-for="cap in plugin.capabilities" :key="cap" size="small" effect="plain">{{ cap }}</el-tag>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.workbench {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.welcome-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.welcome-card h2 {
  margin: 0 0 6px;
}

.welcome-card p {
  margin: 0;
}

.stat-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 16px;
}

.stat-card {
  padding: 18px 20px;
}

.stat-label {
  font-size: 13px;
  color: var(--nexus-muted);
}

.stat-value {
  margin-top: 8px;
  font-size: 28px;
  font-weight: 700;
  color: var(--nexus-primary);
}

.stat-value-small {
  font-size: 20px;
}

.section-header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 14px;
}

.section-header h3 {
  margin: 0;
}

.plugin-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: 14px;
}

.plugin-card {
  border: 1px solid var(--nexus-border);
  border-radius: 10px;
  padding: 16px;
  cursor: pointer;
  transition: border-color 0.2s, box-shadow 0.2s;
}

.plugin-card:hover {
  border-color: var(--nexus-primary);
  box-shadow: 0 8px 24px rgba(47, 91, 234, 0.1);
}

.plugin-title-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.plugin-name {
  font-weight: 600;
}

.plugin-desc {
  margin: 8px 0 12px;
  font-size: 13px;
  line-height: 1.5;
}

.plugin-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
</style>