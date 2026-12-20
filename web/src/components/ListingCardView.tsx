import { Link } from 'react-router-dom'
import type { ListingCard } from '../api/types'
import { CATEGORY_LABELS, date, plural, rub } from '../utils/format'
import { Badge, StoreLogo } from './ui'

export function ExpiryOrVerified({ listing }: { listing: ListingCard }) {
  if (listing.days_to_expiry <= 14) {
    const d = listing.days_to_expiry
    return <Badge tone="warning">Сгорает через {d} {plural(d, 'день', 'дня', 'дней')}</Badge>
  }
  return <Badge tone="trust">Проверено</Badge>
}

export default function ListingCardView({ listing }: { listing: ListingCard }) {
  return (
    <Link to={`/listings/${listing.id}`} className="listing-card">
      <div style={{ display: 'flex', gap: 14, alignItems: 'flex-start' }}>
        <StoreLogo store={listing.store} />
        <div style={{ flex: 1, minWidth: 0 }}>
          <div className="subtitle" style={{ whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
            {listing.store.name}
          </div>
          <div className="secondary">
            {CATEGORY_LABELS[listing.store.category]} · до {date(listing.expires_on)}
          </div>
        </div>
        <Badge tone="primary">−{listing.discount_percent}%</Badge>
      </div>
      <div style={{ display: 'flex', alignItems: 'flex-end', justifyContent: 'space-between', marginTop: 12 }}>
        <div>
          <div className="secondary">
            Номинал {rub(listing.face_value)}
            {listing.balance !== listing.face_value ? ` · остаток ${rub(listing.balance)}` : ''}
          </div>
          <div className="price">{rub(listing.price)}</div>
        </div>
        <ExpiryOrVerified listing={listing} />
      </div>
    </Link>
  )
}
