import type { Tokens } from './types'

export class ApiError extends Error {
  status: number
  code: string
  details: Record<string, unknown>

  constructor(status: number, code: string, message: string, details: Record<string, unknown> = {}) {
    super(message)
    this.status = status
    this.code = code
    this.details = details
  }
}

let accessToken: string | null = null
let refreshing: Promise<boolean> | null = null
let onSessionLost: (() => void) | null = null

export function setAccessToken(token: string | null) {
  accessToken = token
}

export function onSessionExpired(handler: () => void) {
  onSessionLost = handler
}

async function parse(response: Response) {
  if (response.status === 204) return null
  const text = await response.text()
  if (!text) return null
  try {
    return JSON.parse(text)
  } catch {
    return text
  }
}

export async function refreshSession(): Promise<boolean> {
  if (!refreshing) {
    refreshing = (async () => {
      try {
        const response = await fetch('/api/v1/auth/refresh', {
          method: 'POST',
          credentials: 'include',
          headers: { 'Content-Type': 'application/json', 'X-Certify-Client': 'web' },
          body: '{}',
        })
        if (!response.ok) {
          accessToken = null
          return false
        }
        const tokens = (await response.json()) as Tokens
        accessToken = tokens.access_token
        return true
      } catch {
        return false
      } finally {
        setTimeout(() => {
          refreshing = null
        }, 0)
      }
    })()
  }
  return refreshing
}

export interface RequestOptions {
  method?: string
  body?: unknown
  headers?: Record<string, string>
  auth?: boolean
}

export async function api<T>(path: string, options: RequestOptions = {}, retried = false): Promise<T> {
  const headers: Record<string, string> = { 'X-Certify-Client': 'web', ...(options.headers ?? {}) }
  if (options.body !== undefined) headers['Content-Type'] = 'application/json'
  if (accessToken && options.auth !== false) headers['Authorization'] = `Bearer ${accessToken}`
  const response = await fetch(`/api/v1${path}`, {
    method: options.method ?? 'GET',
    headers,
    credentials: 'include',
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  })
  if (response.status === 401 && accessToken && !retried && options.auth !== false) {
    const ok = await refreshSession()
    if (ok) return api<T>(path, options, true)
    onSessionLost?.()
  }
  const data = await parse(response)
  if (!response.ok) {
    const error = data && typeof data === 'object' && 'error' in data ? (data as { error: { code: string; message: string; details?: Record<string, unknown> } }).error : null
    throw new ApiError(response.status, error?.code ?? 'http_' + response.status, error?.message ?? 'Ошибка запроса', error?.details ?? {})
  }
  return data as T
}

export function query(params: Record<string, string | number | boolean | null | undefined>) {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') search.set(key, String(value))
  })
  const text = search.toString()
  return text ? `?${text}` : ''
}

export function newIdempotencyKey() {
  return crypto.randomUUID()
}
