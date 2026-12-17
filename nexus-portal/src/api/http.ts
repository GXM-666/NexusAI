import type { TokenResponse } from '@/types'

export const AUTH_STORAGE_KEY = 'nexus-auth'

export class HttpError extends Error {
  code: string
  status: number
  detail?: string

  constructor(status: number, code: string, message: string, detail?: string) {
    super(message)
    this.status = status
    this.code = code
    this.detail = detail
  }
}

export interface StoredAuth {
  accessToken: string
  refreshToken: string
  user: TokenResponse['user'] | null
}

export function readStoredAuth(): StoredAuth | null {
  try {
    const raw = localStorage.getItem(AUTH_STORAGE_KEY)
    if (!raw) {
      return null
    }
    return JSON.parse(raw) as StoredAuth
  } catch {
    return null
  }
}

export function writeStoredAuth(value: StoredAuth): void {
  localStorage.setItem(AUTH_STORAGE_KEY, JSON.stringify(value))
}

export function clearStoredAuth(): void {
  localStorage.removeItem(AUTH_STORAGE_KEY)
}

async function parseError(response: Response): Promise<HttpError> {
  try {
    const body = (await response.json()) as { code?: string; message?: string; detail?: string }
    return new HttpError(
      response.status,
      body.code || 'INTERNAL_ERROR',
      body.message || response.statusText || '请求失败',
      body.detail
    )
  } catch {
    return new HttpError(response.status, 'INTERNAL_ERROR', response.statusText || '请求失败')
  }
}

async function refreshAccessToken(): Promise<string | null> {
  const stored = readStoredAuth()
  if (!stored?.refreshToken) {
    return null
  }
  const response = await fetch('/api/v1/auth/refresh', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ refreshToken: stored.refreshToken })
  })
  if (!response.ok) {
    return null
  }
  const data = (await response.json()) as TokenResponse
  writeStoredAuth({ accessToken: data.accessToken, refreshToken: data.refreshToken, user: data.user })
  return data.accessToken
}

export async function apiFetch<T>(path: string, options: RequestInit = {}, retryOn401 = true): Promise<T> {
  const stored = readStoredAuth()
  const headers = new Headers(options.headers)
  if (!headers.has('Content-Type') && options.body) {
    headers.set('Content-Type', 'application/json')
  }
  if (stored?.accessToken) {
    headers.set('Authorization', `Bearer ${stored.accessToken}`)
  }
  const response = await fetch(path, { ...options, headers })
  if (response.status === 401 && retryOn401 && !path.includes('/auth/login') && !path.includes('/auth/refresh')) {
    const newToken = await refreshAccessToken()
    if (newToken) {
      const retryHeaders = new Headers(headers)
      retryHeaders.set('Authorization', `Bearer ${newToken}`)
      const retryResponse = await fetch(path, { ...options, headers: retryHeaders })
      if (retryResponse.ok) {
        return (await retryResponse.json()) as T
      }
      throw await parseError(retryResponse)
    }
    clearStoredAuth()
    if (window.location.pathname !== '/login') {
      window.location.assign('/login')
    }
  }
  if (!response.ok) {
    throw await parseError(response)
  }
  return (await response.json()) as T
}

export function apiPost<T>(path: string, body: unknown, retryOn401 = true): Promise<T> {
  return apiFetch<T>(path, { method: 'POST', body: JSON.stringify(body) }, retryOn401)
}