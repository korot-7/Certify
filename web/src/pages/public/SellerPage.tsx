import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { Alert, Empty, Rate, Skeleton } from 'antd'
import { api } from '../../api/client'
import type { Page, PublicUser } from '../../api/types'
import { Avatar } from '../../components/ui'
import { date, plural } from '../../utils/format'

interface Review {
  id: string
  score: number
  text: string | null
  author: PublicUser
  author_role: 'buyer' | 'seller'
  created_at: string
}

export default function SellerPage() {
  const { id } = useParams()
  const [user, setUser] = useState<PublicUser | null>(null)
  const [reviews, setReviews] = useState<Review[]>([])
  const [error, setError] = useState(false)

  useEffect(() => {
    api<PublicUser>(`/users/${id}`, { auth: false })
      .then(setUser)
      .catch(() => setError(true))
    api<Page<Review>>(`/users/${id}/reviews?limit=50`, { auth: false })
      .then((p) => setReviews(p.items))
      .catch(() => setReviews([]))
  }, [id])

  if (error) return <Alert type="warning" showIcon message="Продавец не найден" />
  if (!user) return <Skeleton active />

  return (
    <div style={{ maxWidth: 760, display: 'grid', gap: 16 }}>
      <div className="card" style={{ display: 'flex', gap: 16, alignItems: 'center' }}>
        <Avatar name={user.display_name} size={64} />
        <div>
          <h1 className="h-screen">{user.display_name}</h1>
          <div className="secondary">
            {user.rating ? `★ ${user.rating.toFixed(1).replace('.', ',')} · ` : ''}
            {user.deals_count} {plural(user.deals_count, 'сделка', 'сделки', 'сделок')} · на Certify с {date(user.member_since)}
            {user.phone_verified ? ' · телефон подтверждён' : ''}
          </div>
        </div>
      </div>
      <div className="card">
        <div className="subtitle" style={{ marginBottom: 12 }}>
          Отзывы · {user.reviews_count}
        </div>
        {reviews.length === 0 ? (
          <Empty description="Отзывов пока нет" />
        ) : (
          reviews.map((r) => (
            <div key={r.id} style={{ padding: '12px 0', borderTop: '1px solid var(--line)' }}>
              <div style={{ display: 'flex', justifyContent: 'space-between' }}>
                <strong>
                  {r.author.display_name}
                  <span className="muted" style={{ fontWeight: 400 }}>
                    {' · '}
                    {r.author_role === 'buyer' ? 'покупатель' : 'продавец'}
                  </span>
                </strong>
                <span className="muted">{date(r.created_at)}</span>
              </div>
              <Rate disabled value={r.score} style={{ fontSize: 14 }} />
              {r.text && <div className="secondary" style={{ marginTop: 4 }}>{r.text}</div>}
            </div>
          ))
        )}
      </div>
    </div>
  )
}
