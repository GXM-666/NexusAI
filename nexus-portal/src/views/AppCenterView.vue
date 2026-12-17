<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { fetchChatPlugins } from '@/api/chat'
import type { ChatPlugin } from '@/types'

const router = useRouter()
const plugins = ref<ChatPlugin[]>([])
const loading = ref(true)
const errorMessage = ref('')

onMounted(async () => {
  try {
    plugins.value = await fetchChatPlugins()
  } catch (error) {
    errorMessage.value = error instanceof Error ? error.message : '加载应用中心失败'
  } finally {
    loading.value = false
  }
})

function handleOpenPlugin(pluginId: string): void {
  router.push({ name: 'plugin-chat', params: { pluginId } })
}
</script>

<template>
  <div class="app-center">
    <div class="page-card">
      <div class="center-header">
        <div>
          <h2>应用中心</h2>
          <p class="muted">已启用且当前账号有权限使用的能力插件</p>
        </div>
        <el-button @click="router.push('/chat')">统一对话入口</el-button>
      </div>

      <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" />

      <div v-if="loading" class="muted">加载中...</div>
      <el-empty v-else-if="plugins.length === 0" description="暂无可用应用" />
      <div v-else class="app-grid">
        <div v-for="plugin in plugins" :key="plugin.pluginId" class="app-card">
          <div class="app-card-top">
            <div class="app-icon">{{ plugin.name.slice(0, 1) }}</div>
            <div>
              <div class="app-name">{{ plugin.name }}</div>
              <div class="muted app-version">v{{ plugin.version }} · {{ plugin.pluginId }}</div>
            </div>
          </div>
          <p class="app-desc">{{ plugin.description || '暂无描述' }}</p>
          <div class="app-tags">
            <el-tag v-for="cap in plugin.capabilities" :key="cap" size="small" effect="plain">{{ cap }}</el-tag>
          </div>
          <div class="app-menus">
            <el-button
              v-for="menu in plugin.menu"
              :key="menu.path"
              type="primary"
              plain
              size="small"
              @click="handleOpenPlugin(plugin.pluginId)"
            >
              {{ menu.title }}
            </el-button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.center-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 18px;
}

.center-header h2 {
  margin: 0 0 6px;
}

.center-header p {
  margin: 0;
}

.app-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(300px, 1fr));
  gap: 16px;
}

.app-card {
  border: 1px solid var(--nexus-border);
  border-radius: 12px;
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.app-card-top {
  display: flex;
  align-items: center;
  gap: 12px;
}

.app-icon {
  width: 42px;
  height: 42px;
  border-radius: 10px;
  background: #eef2ff;
  color: var(--nexus-primary);
  font-weight: 700;
  font-size: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.app-name {
  font-weight: 600;
  font-size: 16px;
}

.app-version {
  font-size: 12px;
  margin-top: 2px;
}

.app-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--nexus-muted);
}

.app-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.app-menus {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: auto;
}
</style>