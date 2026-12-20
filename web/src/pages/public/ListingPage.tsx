import { useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { Alert, Skeleton } from 'antd'
import { api, ApiError } from '../../api/client'
import type { ListingCard } from '../../api/types'
import ListingCardView from '../../components/ListingCardView'
import { Avatar, Badge, SafeDealSteps, ShieldIcon, StoreLogo } from '../../components/ui'
import { CATEGORY_LABELS, date, plural, rub } from '../../utils/format'

export default function ListingPage() {
  const { id } = useParams()
  const [listing, setListing] = useState<ListingCard | null>(null)
  const [similar, setSimilar] = useState<ListingCard[]>([])
  const [error, setError] = useState<string | null>(null)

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
                  <div style={{ fontWeight: 600 }}>
                    {listing.verification.method === 'api' ? 'Проверено через магазин' : 'Проверено модератором Certify'}
                  </div>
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

          <Link to={`/users/${seller.id}`} className="card" style={{ display: 'flex', gap: 14, alignItems: 'center', color: 'inherit', textDecoration: 'none' }}>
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
          <div className="caption">Купить в приложении</div>
          <div className="display" style={{ margin: '8px 0 16px' }}>
            {rub(listing.price)}
          </div>
          {available ? (
            <>
              <a className="btn btn-primary" style={{ width: '100%' }} href={`certify://listings/${listing.id}`}>
                Купить за {rub(listing.price)}
              </a>
              <p className="secondary" style={{ textAlign: 'center', margin: '12px 0 0' }}>
                Бронь на 15 минут · оплата картой или СБП
              </p>
            </>
          ) : (
            <Alert type="info" showIcon message="Сертификат сейчас забронирован другим покупателем" />
          )}
          <div className="secondary" style={{ marginTop: 20, borderTop: '1px solid var(--line)', paddingTop: 16 }}>
            Покупка доступна в мобильном приложении Certify: установите его, войдите и откройте этот сертификат — ссылка откроется в приложении
            автоматически.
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
