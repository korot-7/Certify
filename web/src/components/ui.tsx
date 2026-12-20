import type { CSSProperties, ReactNode } from 'react'
import type { Store } from '../api/types'
import { initials, type Tone } from '../utils/format'

export function Badge({ tone, children, style }: { tone: Tone; children: ReactNode; style?: CSSProperties }) {
  return (
    <span className={`badge tone-${tone}`} style={style}>
      {children}
    </span>
  )
}

export function StoreLogo({ store, size = 48 }: { store: Pick<Store, 'name' | 'brand_color' | 'logo_url'>; size?: number }) {
  if (store.logo_url) {
    return <img src={store.logo_url} alt={store.name} width={size} height={size} style={{ borderRadius: 12, objectFit: 'cover' }} />
  }
  return (
    <span className="store-logo" style={{ width: size, height: size, background: store.brand_color ?? '#141826', fontSize: size * 0.3 }}>
      {initials(store.name)}
    </span>
  )
}

export function Avatar({ name, size = 44 }: { name: string; size?: number }) {
  return (
    <span
      style={{
        width: size,
        height: size,
        borderRadius: '50%',
        background: 'var(--primary-50)',
        color: 'var(--primary)',
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        fontWeight: 700,
        flex: 'none',
      }}
    >
      {name.slice(0, 1).toUpperCase()}
    </span>
  )
}

export function ShieldIcon({ size = 20, color = 'currentColor' }: { size?: number; color?: string }) {
  return (
    <svg width={size} height={size} viewBox="0 0 24 24" fill="none" stroke={color} strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6l8-3z" />
      <path d="M8.5 12l2.5 2.5 4.5-5" />
    </svg>
  )
}

export function SearchIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="#6B7183" strokeWidth="2" strokeLinecap="round">
      <circle cx="11" cy="11" r="7" />
      <path d="M20 20l-3.5-3.5" />
    </svg>
  )
}

export function BrandMark() {
  return <img className="brand-mark" src="/favicon.svg" alt="" />
}

export function SafeDealSteps() {
  const steps = [
    'Оплачиваете — деньги удерживаются, продавец их пока не получает',
    'Сразу получаете код и 72 часа, чтобы проверить его в магазине',
    'Код сработал — подтверждаете, и продавец получает деньги',
    'Код не сработал — открываете спор и получаете деньги назад',
  ]
  return (
    <ol className="steps-list">
      {steps.map((text, i) => (
        <li key={text}>
          <span className="step-num">{i + 1}</span>
          <span>{text}</span>
        </li>
      ))}
    </ol>
  )
}
