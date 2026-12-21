import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { Alert, App, Button, Input, Modal, Skeleton, Switch } from 'antd'
import { api } from '../../api/client'
import type { AppNotification, Me, Page, Payout, PayoutMethod, Referral, SessionInfo } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import { Avatar, Badge } from '../../components/ui'
import { errorText } from '../../utils/errors'
import { dateTime, plural, rub } from '../../utils/format'
import { Banner, RequireUser } from './shared'

function NotificationsContent() {
  const { reloadMe } = useAuth()
  const navigate = useNavigate()
  const [items, setItems] = useState<AppNotification[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    api<Page<AppNotification>>('/me/notifications?limit=100')
      .then((p) => setItems(p.items))
      .catch((e) => setError(errorText(e)))
  }, [])

  useEffect(load, [load])

  const open = async (n: AppNotification) => {
    if (!n.read_at) await api(`/me/notifications/${n.id}/read`, { method: 'POST' }).catch(() => null)
    reloadMe()
    const p = n.payload ?? {}
    if (typeof p.dispute_id === 'string') navigate(`/disputes/${p.dispute_id}`)
    else if (typeof p.deal_id === 'string') navigate(`/deals/${p.deal_id}`)
    else if (typeof p.listing_id === 'string') navigate('/deals?tab=listings')
    else load()
  }

  return (
    <div style={{ maxWidth: 760 }}>
      <div style={{ display: 'flex', alignItems: 'center', marginBottom: 16 }}>
        <h1 className="h-screen" style={{ margin: 0, flex: 1 }}>
          Уведомления
        </h1>
        <Button
          onClick={async () => {
            await api('/me/notifications/read-all', { method: 'POST' }).catch(() => null)
            reloadMe()
            load()
          }}
        >
          Прочитать все
        </Button>
      </div>
      {error && <Alert type="error" showIcon message={error} />}
      {items === null ? (
        <Skeleton active />
      ) : items.length === 0 ? (
        <div className="card" style={{ textAlign: 'center', padding: 40 }}>
          <div className="subtitle">Пока тихо</div>
          <p className="secondary">Здесь появятся новости о ваших сделках и объявлениях</p>
        </div>
      ) : (
        <div style={{ display: 'grid', gap: 8 }}>
          {items.map((n) => (
            <button key={n.id} type="button" className="listing-card notification" onClick={() => open(n)}>
              <span className={`dot${n.read_at ? '' : ' unread'}`} />
              <span style={{ flex: 1, textAlign: 'left' }}>
                <span style={{ fontWeight: 600, display: 'block' }}>{n.title}</span>
                <span className="secondary" style={{ display: 'block' }}>
                  {n.body}
                </span>
                <span className="caption">{dateTime(n.created_at)}</span>
              </span>
            </button>
          ))}
        </div>
      )}
    </div>
  )
}

export function NotificationsPage() {
  return (
    <RequireUser>
      <NotificationsContent />
    </RequireUser>
  )
}

const PAYOUT_LABELS: Record<string, { label: string; tone: 'trust' | 'danger' | 'neutral' | 'primary' }> = {
  pending: { label: 'Ожидает отправки', tone: 'neutral' },
  sent: { label: 'Отправлена', tone: 'primary' },
  succeeded: { label: 'Зачислена', tone: 'trust' },
  failed: { label: 'Не прошла', tone: 'danger' },
}

function ProfileContent() {
  const { me, reloadMe, logout, logoutAll } = useAuth()
  const { message } = App.useApp()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const [methods, setMethods] = useState<PayoutMethod[]>([])
  const [payouts, setPayouts] = useState<Payout[] | null>(null)
  const [referral, setReferral] = useState<Referral | null>(null)
  const [sessions, setSessions] = useState<SessionInfo[]>([])
  const [error, setError] = useState<string | null>(null)
  const [nameOpen, setNameOpen] = useState(false)
  const [name, setName] = useState('')
  const bound = useRef(false)

  const load = useCallback(async () => {
    try {
      const [m, p, r, s] = await Promise.all([
        api<PayoutMethod[]>('/me/payout-methods'),
        api<Page<Payout>>('/me/payouts?limit=50'),
        api<Referral>('/me/referral'),
        api<SessionInfo[]>('/me/sessions'),
      ])
      setMethods(m)
      setPayouts(p.items)
      setReferral(r)
      setSessions(s)
    } catch (e) {
      setError(errorText(e))
    }
  }, [])

  useEffect(() => {
    const token = params.get('token')
    if (token && !bound.current) {
      bound.current = true
      api('/me/payout-methods', { method: 'POST', body: { provider_token: token } })
        .then(() => message.success('Карта привязана'))
        .catch((e) => message.error(errorText(e)))
        .finally(() => {
          setParams({}, { replace: true })
          reloadMe()
          load()
        })
    } else {
      load()
    }
  }, [params, setParams, load, reloadMe, message])

  if (!me) return null

  const update = async (body: Partial<Me>) => {
    try {
      await api('/me', { method: 'PATCH', body })
      await reloadMe()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  const bindCard = async () => {
    try {
      const { widget_url } = await api<{ widget_url: string }>('/me/payout-methods/widget', {
        method: 'POST',
        body: { return_url: `${window.location.origin}/profile` },
      })
      window.location.assign(widget_url)
    } catch (e) {
      message.error(errorText(e))
    }
  }

  return (
    <div style={{ maxWidth: 860, display: 'grid', gap: 16 }}>
      <h1 className="h-screen" style={{ margin: 0 }}>
        Профиль
      </h1>
      {error && <Alert type="error" showIcon message={error} />}
      <div className="card" style={{ display: 'flex', gap: 16, alignItems: 'center', flexWrap: 'wrap' }}>
        <Avatar name={me.display_name} size={64} />
        <div style={{ flex: 1, minWidth: 200 }}>
          <div className="subtitle">
            {me.display_name}{' '}
            <Button
              type="link"
              size="small"
              onClick={() => {
                setName(me.display_name)
                setNameOpen(true)
              }}
            >
              изменить
            </Button>
          </div>
          <div className="secondary">
            {me.email} · {me.phone ?? 'телефон не указан'} {me.phone_verified ? '· подтверждён' : ''}
          </div>
        </div>
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 110px)', gap: 8 }}>
          <div className="stat-box">
            <div className="caption">Рейтинг</div>
            <div className="subtitle">{me.rating ? `★ ${me.rating.toFixed(1).replace('.', ',')}` : '—'}</div>
          </div>
          <div className="stat-box">
            <div className="caption">Сделок</div>
            <div className="subtitle">{me.deals_count}</div>
          </div>
          <div className="stat-box">
            <div className="caption">Отзывов</div>
            <div className="subtitle">{me.reviews_count}</div>
          </div>
        </div>
      </div>

      {!me.phone_verified && (
        <Banner
          tone="warning"
          title="Подтвердите телефон"
          text="Без этого нельзя покупать и продавать"
          extra={
            <Link className="btn btn-primary" to="/phone?next=/profile">
              Подтвердить
            </Link>
          }
        />
      )}
      {me.commission_discounts > 0 && (
        <Banner
          tone="trust"
          title={`Комиссия 5% на ${me.commission_discounts} ${plural(me.commission_discounts, 'продажу', 'продажи', 'продаж')}`}
          text="Бонус за приглашённых друзей"
        />
      )}

      <div className="profile-grid">
        <div className="card" style={{ display: 'grid', gap: 12, alignContent: 'start' }}>
          <div className="subtitle">Карта для выплат</div>
          {methods.length === 0 ? (
            <div className="secondary">Не привязана — деньги за продажи будут ждать, пока вы её не добавите</div>
          ) : (
            methods.map((m) => (
              <div key={m.id} style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <b className="code-secret" style={{ flex: 1 }}>
                  {m.card_mask}
                </b>
                {m.is_default && <Badge tone="trust">Основная</Badge>}
                <Button
                  danger
                  size="small"
                  onClick={async () => {
                    await api(`/me/payout-methods/${m.id}`, { method: 'DELETE' }).catch((e) => message.error(errorText(e)))
                    reloadMe()
                    load()
                  }}
                >
                  Отвязать
                </Button>
              </div>
            ))
          )}
          <Button onClick={bindCard}>{methods.length ? 'Заменить карту' : 'Привязать карту'}</Button>
          <div className="caption" style={{ textTransform: 'none', letterSpacing: 0 }}>
            Карта вводится на странице платёжного провайдера — Certify не видит её номер
          </div>
        </div>

        <div className="card" style={{ display: 'grid', gap: 12, alignContent: 'start' }}>
          <div className="subtitle">Пригласить друга</div>
          {referral ? (
            <>
              <div className="secondary">Когда друг завершит первую сделку, ваша следующая продажа пройдёт с комиссией 5%</div>
              <div className="code-box">
                <span>{referral.code}</span>
                <Button
                  type="link"
                  onClick={() => {
                    navigator.clipboard?.writeText(referral.link)
                    message.success('Ссылка скопирована')
                  }}
                >
                  Копировать ссылку
                </Button>
              </div>
              <div className="secondary">
                Приглашено: {referral.invited_count} · с бонусом: {referral.rewarded_count} · доступно скидок: {referral.rewards_available}
              </div>
            </>
          ) : (
            <Skeleton active paragraph={{ rows: 2 }} />
          )}
        </div>

        <div className="card" style={{ display: 'grid', gap: 12, alignContent: 'start' }}>
          <div className="subtitle">Уведомления</div>
          <label style={{ display: 'flex', justifyContent: 'space-between' }}>
            Push-уведомления в приложении
            <Switch checked={me.notify_push} onChange={(v) => update({ notify_push: v })} />
          </label>
          <label style={{ display: 'flex', justifyContent: 'space-between' }}>
            Письма на e-mail
            <Switch checked={me.notify_email} onChange={(v) => update({ notify_email: v })} />
          </label>
        </div>

        <div className="card" style={{ display: 'grid', gap: 10, alignContent: 'start' }}>
          <div className="subtitle">Активные сеансы</div>
          <div style={{ display: 'grid', gap: 10, maxHeight: 260, overflowY: 'auto' }}>
            {sessions.map((s) => (
              <div key={s.id} style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                <div style={{ flex: 1 }}>
                  <div style={{ fontWeight: 600 }}>{s.device_name ?? 'Неизвестное устройство'}</div>
                  <div className="secondary">
                    {s.ip ?? '—'} · вход {dateTime(s.created_at)}
                  </div>
                </div>
                {s.current && <Badge tone="trust">Этот сеанс</Badge>}
              </div>
            ))}
          </div>
          <Button
            danger
            onClick={async () => {
              await logoutAll()
              navigate('/')
            }}
          >
            Выйти на всех устройствах
          </Button>
        </div>
      </div>

      <div className="card">
        <div className="subtitle" style={{ marginBottom: 12 }}>
          История выплат
        </div>
        {payouts === null ? (
          <Skeleton active />
        ) : payouts.length === 0 ? (
          <div className="secondary">Выплат пока нет — они появятся после первой продажи</div>
        ) : (
          <div style={{ display: 'grid', gap: 10 }}>
            {payouts.map((p) => (
              <div key={p.id} style={{ display: 'flex', alignItems: 'center', gap: 12, borderBottom: '1px solid var(--line)', paddingBottom: 10 }}>
                <div style={{ flex: 1 }}>
                  <div style={{ fontWeight: 600 }}>{p.deal_number ? <Link to={`/deals/${p.deal_id}`}>Сделка № {p.deal_number}</Link> : 'Выплата'}</div>
                  <div className="secondary">
                    {dateTime(p.created_at)} · {p.card_mask ?? ''}
                    {p.status === 'failed' && p.last_error ? ` · ${p.last_error}` : ''}
                  </div>
                </div>
                <Badge tone={PAYOUT_LABELS[p.status]?.tone ?? 'neutral'}>{PAYOUT_LABELS[p.status]?.label ?? p.status}</Badge>
                <b style={{ minWidth: 100, textAlign: 'right' }}>{rub(p.amount)}</b>
              </div>
            ))}
          </div>
        )}
      </div>

      <div>
        <Button
          size="large"
          danger
          onClick={async () => {
            await logout()
            navigate('/')
          }}
        >
          Выйти
        </Button>
      </div>

      <Modal
        open={nameOpen}
        title="Имя в профиле"
        okText="Сохранить"
        cancelText="Отмена"
        onCancel={() => setNameOpen(false)}
        onOk={async () => {
          await update({ display_name: name.trim() })
          setNameOpen(false)
        }}
      >
        <Input size="large" value={name} onChange={(e) => setName(e.target.value)} maxLength={40} />
      </Modal>
    </div>
  )
}

export function ProfilePage() {
  return (
    <RequireUser>
      <ProfileContent />
    </RequireUser>
  )
}
