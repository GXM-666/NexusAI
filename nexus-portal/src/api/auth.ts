import { apiFetch, apiPost } from '@/api/http'
import type { MenuItem, TokenResponse, UserInfo } from '@/types'

export function loginApi(username: string, password: string): Promise<TokenResponse> {
  return apiPost<TokenResponse>('/api/v1/auth/login', { username, password }, false)
}

export function refreshApi(refreshToken: string): Promise<TokenResponse> {
  return apiPost<TokenResponse>('/api/v1/auth/refresh', { refreshToken }, false)
}

export function meApi(): Promise<UserInfo> {
  return apiFetch<UserInfo>('/api/v1/auth/me')
}

export function menusApi(): Promise<MenuItem[]> {
  return apiFetch<MenuItem[]>('/api/v1/plugins/menus')
}