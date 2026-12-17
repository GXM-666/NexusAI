import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { loginApi, meApi, menusApi } from '@/api/auth'
import { clearStoredAuth, readStoredAuth, writeStoredAuth } from '@/api/http'
import type { MenuItem, UserInfo } from '@/types'

export const useAuthStore = defineStore('auth', () => {
  const initial = readStoredAuth()
  const accessToken = ref(initial?.accessToken ?? '')
  const refreshToken = ref(initial?.refreshToken ?? '')
  const user = ref<UserInfo | null>(initial?.user ?? null)
  const menus = ref<MenuItem[]>([])
  const menusLoaded = ref(false)

  const isAuthenticated = computed(() => Boolean(accessToken.value))
  const isAdmin = computed(() => Boolean(user.value?.roles.includes('ADMIN')))
  const displayName = computed(() => user.value?.nickname || user.value?.username || '')

  async function login(username: string, password: string): Promise<void> {
    const data = await loginApi(username, password)
    accessToken.value = data.accessToken
    refreshToken.value = data.refreshToken
    user.value = data.user
    writeStoredAuth({ accessToken: data.accessToken, refreshToken: data.refreshToken, user: data.user })
    await fetchMenus()
  }

  async function fetchMenus(): Promise<void> {
    menus.value = await menusApi()
    menusLoaded.value = true
  }

  async function fetchMe(): Promise<void> {
    const profile = await meApi()
    user.value = profile
    writeStoredAuth({ accessToken: accessToken.value, refreshToken: refreshToken.value, user: profile })
  }

  function logout(): void {
    accessToken.value = ''
    refreshToken.value = ''
    user.value = null
    menus.value = []
    menusLoaded.value = false
    clearStoredAuth()
  }

  function hasPermission(code?: string): boolean {
    if (!code) {
      return true
    }
    return isAdmin.value || Boolean(user.value?.permissions.includes(code))
  }

  return {
    accessToken,
    refreshToken,
    user,
    menus,
    menusLoaded,
    isAuthenticated,
    isAdmin,
    displayName,
    login,
    fetchMenus,
    fetchMe,
    logout,
    hasPermission
  }
})