import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { Alert, Button, Skeleton } from 'antd'
import { api, ApiError } from '../../api/client'
import type { Deal, ListingCard } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import { errorText } from '../../utils/errors'
import { goToPayment, paymentReturnUrl } from '../client/DealPages'
import ListingCardView from '../../components/ListingCardView'
import { Avatar, Badge, SafeDealSteps, ShieldIcon, StoreLogo } from '../../components/ui'
import { CATEGORY_LABELS, date, plural, rub } from '../../utils/format'

export default function ListingPage() {
  const { id } = useParams()
  const [listing, setListing] = useState<ListingCard | null>(null)
  const [similar, setSimilar] = useState<ListingCard[]>([])
  const [error, setError] = useState<string | null>(null)
  const [buyError, setBuyError] = useState<string | null>(null)
  const [buying, setBuying] = useState(false)
  const { me } = useAuth()
  const navigate = useNavigate()
  const idempotencyKey = useMemo(() => crypto.randomUUID(), [])

  useEffect(() => {
    setListing(null)
    setError(null)
    api<ListingCard>(`/listings/${id}`, { auth: false })
      .then(setListing)
      .catch((e) => setError(e instanceof ApiError && e.status === 404 ? 'Сертификат не найден или уже продан' : 'Не удалось загрузить сертификат'))
    api<ListingCard[]>(`/listings/${id}/similar`, { auth: false })
      .then(setSimilar)
      .catch(() => setSimilar([]))
  }, [id])

  if (error) {
    return (
      <div style={{ maxWidth: 640 }}>
        <Alert type="warning" showIcon message={error} />
        <p style={{ marginTop: 16 }}>
          <Link to="/">← Вернуться в каталог</Link>
        </p>
      </div>
    )
  }
  if (!listing) return <Skeleton active paragraph={{ rows: 10 }} />

  const seller = listing.seller
  const available = listing.status === 'active'
  const mine = me?.id === seller.id
  const staff = me !== null && me.role !== 'user'

  const buy = async () => {
    if (!me) {
      navigate(`/login?next=${encodeURIComponent(`/listings/${listing.id}`)}`)
      return
    }
    if (!me.phone_verified) {
      navigate(`/phone?next=${encodeURIComponent(`/listings/${listing.id}`)}`)
      return
    }
    setBuying(true)
    setBuyError(null)
    try {
      const deal = await api<Deal>('/deals', {
        method: 'POST',
        body: { listing_id: listing.id, return_url: paymentReturnUrl() },
        headers: { 'Idempotency-Key': idempotencyKey },
      })
      if (deal.payment?.confirmation_url) goToPayment(deal.id, deal.payment.confirmation_url)
      else navigate(`/deals/${deal.id}`)
    } catch (e) {
      if (e instanceof ApiError && e.code === 'phone_not_verified') {
        navigate(`/phone?next=${encodeURIComponent(`/listings/${listing.id}`)}`)
        return
      }
      setBuyError(errorText(e))
      setBuying(false)
    }
  }

  return (
    <div>
      <Link to="/" className="secondary" style={{ textDecoration: 'none' }}>
        ← Каталог
      </Link>
      <div style={{ display: 'grid', gridTemplateColumns: 'minmax(0, 1fr) 380px', gap: 24, marginTop: 16, alignItems: 'start' }} className="listing-layout">
        <div style={{ display: 'grid', gap: 16 }}>
          <div className="card">
            <div style={{ display: 'flex', gap: 16, alignItems: 'center' }}>
              <StoreLogo store={listing.store} size={64} />
              <div style={{ flex: 1 }}>
                <h1 className="h-screen">Сертификат {listing.store.name}</h1>
                <div className="secondary">{CATEGORY_LABELS[listing.store.category]}</div>
              </div>
              <Badge tone="primary">−{listing.discount_percent}%</Badge>
            </div>
            <div style={{ marginTop: 20, display: 'flex', alignItems: 'baseline', gap: 12 }}>
              <span className="display">{rub(listing.price)}</span>
              <span className="badge tone-trust">Экономия {rub(listing.savings)}</span>
            </div>
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 8, marginTop: 20 }}>
              <div className="stat-box">
                <div className="caption">Номинал</div>
                <div className="subtitle">{rub(listing.face_value)}</div>
              </div>
              <div className="stat-box">
                <div className="caption">Остаток</div>
                <div className="subtitle">{rub(listing.balance)}</div>
              </div>
              <div className="stat-box">
                <div className="caption">Действует до</div>
                <div className="subtitle">{date(listing.expires_on)}</div>
              </div>
            </div>
            {listing.verification && (
              <div className="trust-banner" style={{ marginTop: 16 }}>
                <ShieldIcon />
                <div>
                  <div style={{ fontWeight: 600 }}>{listing.verification.method === 'api' ? 'Проверено через магазин' : 'Проверено модератором Certify'}</div>
                  <div style={{ fontSize: 14 }}>
                    {date(listing.verification.verified_at)} · остаток {rub(listing.balance)} подтверждён
                  </div>
                </div>
              </div>
            )}
            {listing.days_to_expiry <= 14 && (
              <Alert
                style={{ marginTop: 12 }}
                type="warning"
                showIcon
                message={`Сгорает через ${listing.days_to_expiry} ${plural(listing.days_to_expiry, 'день', 'дня', 'дней')} — успейте воспользоваться`}
              />
            )}
          </div>

          <Link
            to={`/users/${seller.id}`}
            className="card"
            style={{ display: 'flex', gap: 14, alignItems: 'center', color: 'inherit', textDecoration: 'none' }}
          >
            <Avatar name={seller.display_name} />
            <div style={{ flex: 1 }}>
              <div style={{ fontWeight: 600 }}>{seller.display_name}</div>
              <div className="secondary">
                {seller.rating ? `★ ${seller.rating.toFixed(1).replace('.', ',')} · ` : ''}
                {seller.deals_count} {plural(seller.deals_count, 'сделка', 'сделки', 'сделок')}
                {seller.phone_verified ? ' · телефон подтверждён' : ''}
              </div>
            </div>
            <span className="muted">›</span>
          </Link>

          <div className="card">
            <div className="subtitle" style={{ marginBottom: 16 }}>
              Как проходит безопасная сделка
            </div>
            <SafeDealSteps />
          </div>
        </div>

        <aside className="card" style={{ position: 'sticky', top: 92 }}>
          <div className="caption">Безопасная покупка</div>
          <div className="display" style={{ margin: '8px 0 16px' }}>
            {rub(listing.price)}
          </div>
          {buyError && <Alert type="error" showIcon message={buyError} style={{ marginBottom: 12 }} />}
          {mine ? (
            <Alert
              type="info"
              showIcon
              message="Это ваш сертификат"
              description={<Link to="/deals?tab=listings">Управлять в «Мои сделки → Объявления»</Link>}
            />
          ) : staff ? (
            <Alert type="info" showIcon message="Сотрудники не могут покупать сертификаты" />
          ) : available ? (
            <>
              <Button type="primary" size="large" block loading={buying} onClick={buy} style={{ height: 52 }}>
                Купить за {rub(listing.price)}
              </Button>
              <p className="secondary" style={{ textAlign: 'center', margin: '12px 0 0' }}>
                Бронь на 15 минут · оплата картой или СБП
              </p>
            </>
          ) : (
            <Alert type="info" showIcon message="Сертификат сейчас забронирован другим покупателем" />
          )}
          <div className="secondary" style={{ marginTop: 20, borderTop: '1px solid var(--line)', paddingTop: 16 }}>
            Деньги удерживаются, пока вы не проверите код в магазине. Если код не сработает — откройте спор, и мы вернём деньги.
          </div>
        </aside>
      </div>

      {similar.length > 0 && (
        <section style={{ marginTop: 32 }}>
          <h2 className="h-screen" style={{ marginBottom: 16 }}>
            Похожие сертификаты
          </h2>
          <div className="listing-grid">
            {similar.map((item) => (
              <ListingCardView key={item.id} listing={item} />
            ))}
          </div>
        </section>
      )}
    </div>
  )
}
