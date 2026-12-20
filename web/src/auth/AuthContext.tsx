import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react'
import { api, ApiError, onSessionExpired, refreshSession, setAccessToken } from '../api/client'
import type { Me, Tokens } from '../api/types'

const IDLE_LIMIT_MS = 30 * 60 * 1000

interface AuthState {
  me: Me | null
  ready: boolean
  login: (email: string, password: string, totp?: string) => Promise<Me>
  logout: () => Promise<void>
}

const AuthContext = createContext<AuthState | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [me, setMe] = useState<Me | null>(null)
  const [ready, setReady] = useState(false)
  const lastActivity = useRef(Date.now())

  const loadMe = useCallback(async () => {
    const profile = await api<Me>('/me')
    setMe(profile)
    return profile
  }, [])

  useEffect(() => {
    onSessionExpired(() => {
      setAccessToken(null)
      setMe(null)
    })
    refreshSession()
      .then(async (ok) => {
        if (ok) await loadMe().catch(() => setMe(null))
      })
      .finally(() => setReady(true))
  }, [loadMe])

  const logout = useCallback(async () => {
    await api('/auth/logout', { method: 'POST' }).catch(() => null)
    setAccessToken(null)
    setMe(null)
  }, [])

  useEffect(() => {
    if (!me) return
    const touch = () => {
      lastActivity.current = Date.now()
    }
    const events = ['mousemove', 'keydown', 'click', 'scroll', 'touchstart']
    events.forEach((e) => window.addEventListener(e, touch, { passive: true }))
    const timer = window.setInterval(() => {
      if (Date.now() - lastActivity.current > IDLE_LIMIT_MS) {
        logout()
      }
    }, 30_000)
    return () => {
      events.forEach((e) => window.removeEventListener(e, touch))
      window.clearInterval(timer)
    }
  }, [me, logout])

  const login = useCallback(
    async (email: string, password: string, totp?: string) => {
      const tokens = await api<Tokens>('/auth/login', {
        method: 'POST',
        auth: false,
        body: { email, password, totp_code: totp || undefined, device_name: 'Веб-панель Certify' },
      })
      setAccessToken(tokens.access_token)
      const profile = await loadMe()
      if (profile.role === 'user') {
        await logout()
        throw new ApiError(403, 'not_staff', 'Панель доступна только модераторам и администраторам')
      }
      lastActivity.current = Date.now()
      return profile
    },
    [loadMe, logout],
  )

  const value = useMemo(() => ({ me, ready, login, logout }), [me, ready, login, logout])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('AuthProvider missing')
  return ctx
}
