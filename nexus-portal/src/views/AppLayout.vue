<script setup lang="ts">
import { onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

onMounted(async () => {
  try {
    if (!authStore.user) {
      await authStore.fetchMe()
    }
    if (!authStore.menusLoaded) {
      await authStore.fetchMenus()
    }
  } catch {
    authStore.logout()
    await router.replace('/login')
  }
})

async function handleLogout(): Promise<void> {
  authStore.logout()
  await router.replace('/login')
}
</script>

<template>
  <el-container class="layout-root">
    <el-aside width="220px" class="layout-aside">
      <div class="layout-logo">
        <span class="layout-logo-mark">N</span>
        <span class="layout-logo-text">NexusAI</span>
      </div>
      <el-menu :default-active="route.path" router class="layout-menu">
        <el-menu-item index="/workbench">
          <el-icon><Monitor /></el-icon>
          <span>工作台</span>
        </el-menu-item>
        <el-menu-item index="/apps">
          <el-icon><Grid /></el-icon>
          <span>应用中心</span>
        </el-menu-item>
        <el-menu-item index="/chat">
          <el-icon><ChatDotRound /></el-icon>
          <span>统一对话</span>
        </el-menu-item>
        <el-menu-item v-if="authStore.isAdmin" index="/dashboard">
          <el-icon><TrendCharts /></el-icon>
          <span>运营看板</span>
        </el-menu-item>
        <template v-if="authStore.menus.length > 0">
          <div class="menu-section-title">插件应用</div>
          <el-menu-item v-for="item in authStore.menus" :key="item.path" :index="item.path">
            <el-icon><Connection /></el-icon>
            <span>{{ item.title }}</span>
          </el-menu-item>
        </template>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="layout-header">
        <div class="header-title">AI 数据中台</div>
        <div class="header-user">
          <el-tag v-if="authStore.isAdmin" type="warning" size="small">管理员</el-tag>
          <span class="header-username">{{ authStore.displayName }}</span>
          <el-button link type="primary" @click="handleLogout">
            <el-icon><SwitchButton /></el-icon>
            退出登录
          </el-button>
        </div>
      </el-header>
      <el-main class="layout-main">
        <router-view></router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<style scoped>
.layout-root {
  height: 100%;
}

.layout-aside {
  background: #ffffff;
  border-right: 1px solid var(--nexus-border);
  display: flex;
  flex-direction: column;
}

.layout-logo {
  height: 60px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 18px;
  border-bottom: 1px solid var(--nexus-border);
}

.layout-logo-mark {
  width: 30px;
  height: 30px;
  border-radius: 8px;
  background: var(--nexus-primary);
  color: #ffffff;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
}

.layout-logo-text {
  font-size: 17px;
  font-weight: 700;
}

.layout-menu {
  border-right: none;
  padding: 10px 8px;
  flex: 1;
}

.menu-section-title {
  padding: 14px 16px 6px;
  font-size: 12px;
  color: var(--nexus-muted);
}

.layout-header {
  height: 60px;
  background: #ffffff;
  border-bottom: 1px solid var(--nexus-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 22px;
}

.header-title {
  font-size: 15px;
  font-weight: 600;
}

.header-user {
  display: flex;
  align-items: center;
  gap: 10px;
}

.header-username {
  font-size: 14px;
}

.layout-main {
  padding: 20px;
  overflow: auto;
}
</style>