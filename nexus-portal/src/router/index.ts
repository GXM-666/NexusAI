import { createRouter, createWebHistory } from 'vue-router'
import { readStoredAuth } from '@/api/http'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { public: true }
    },
    {
      path: '/',
      component: () => import('@/views/AppLayout.vue'),
      redirect: '/workbench',
      children: [
        { path: 'workbench', name: 'workbench', component: () => import('@/views/WorkbenchView.vue') },
        { path: 'apps', name: 'apps', component: () => import('@/views/AppCenterView.vue') },
        { path: 'chat', name: 'chat', component: () => import('@/views/ChatView.vue') },
        { path: 'dashboard', name: 'dashboard', component: () => import('@/views/DashboardView.vue') },
        { path: 'apps/:pluginId', name: 'plugin-chat', component: () => import('@/views/ChatView.vue') }
      ]
    },
    { path: '/:pathMatch(.*)*', redirect: '/workbench' }
  ]
})

router.beforeEach((to) => {
  const auth = readStoredAuth()
  if (!to.meta.public && !auth?.accessToken) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && auth?.accessToken) {
    return { name: 'workbench' }
  }
  return true
})

export default router