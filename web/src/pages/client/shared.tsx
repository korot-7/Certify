import { useEffect, useState, type ReactNode } from 'react'
import { Navigate, useLocation } from 'react-router-dom'
import { Skeleton } from 'antd'
import { useAuth } from '../../auth/AuthContext'

export function safeNext(value: string | null) {
  return value && value.startsWith('/') && !value.startsWith('//') ? value : '/'
}

export function RequireUser({ children }: { children: ReactNode }) {
  const { me, ready } = useAuth()
  const location = useLocation()
  if (!ready) return <Skeleton active paragraph={{ rows: 6 }} />
  if (!me) return <Navigate to={`/login?next=${encodeURIComponent(location.pathname + location.search)}`} replace />
  return <>{children}</>
}

export function useNow(intervalMs = 1000) {
  const [now, setNow] = useState(Date.now())
  useEffect(() => {
    const t = window.setInterval(() => setNow(Date.now()), intervalMs)
    return () => window.clearInterval(t)
  }, [intervalMs])
  return now
}

export function timeLeft(until: string | null | undefined, now: number) {
  if (!until) return null
  const ms = Math.max(0, new Date(until).getTime() - now)
  const total = Math.floor(ms / 1000)
  const h = Math.floor(total / 3600)
  const m = Math.floor((total % 3600) / 60)
  const s = total % 60
  const pad = (n: number) => String(n).padStart(2, '0')
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${m}:${pad(s)}`
}

export function AuthCard({ title, subtitle, children }: { title: string; subtitle?: ReactNode; children: ReactNode }) {
  return (
    <div style={{ display: 'flex', justifyContent: 'center' }}>
      <div className="card" style={{ width: 440, maxWidth: '100%', padding: 32 }}>
        <h1 className="h-screen" style={{ marginBottom: 4 }}>
          {title}
        </h1>
        {subtitle && (
          <p className="secondary" style={{ marginTop: 0, marginBottom: 24 }}>
            {subtitle}
          </p>
        )}
        {children}
      </div>
    </div>
  )
}

export function Banner({
  tone,
  title,
  text,
  extra,
}: {
  tone: 'primary' | 'trust' | 'warning' | 'danger' | 'neutral'
  title: ReactNode
  text?: ReactNode
  extra?: ReactNode
}) {
  return (
    <div className={`banner tone-${tone}`}>
      <div style={{ flex: 1 }}>
        <div style={{ fontWeight: 600 }}>{title}</div>
        {text && <div style={{ fontSize: 14, marginTop: 2 }}>{text}</div>}
      </div>
      {extra}
    </div>
  )
}
