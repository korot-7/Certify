import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Alert, Button, DatePicker, Input, InputNumber, Skeleton, Steps, Upload } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { api, ApiError } from '../../api/client'
import type { CreateListingResult, MyListing, Page, PriceHint, Store } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import { SearchIcon, StoreLogo } from '../../components/ui'
import { errorText } from '../../utils/errors'
import { CATEGORY_LABELS, rub } from '../../utils/format'
import { useUploads } from './DealPages'
import { Banner, RequireUser } from './shared'

function StoreStep({ onPick }: { onPick: (s: Store) => void }) {
  const [query, setQuery] = useState('')
  const [stores, setStores] = useState<Store[] | null>(null)

  useEffect(() => {
    const t = window.setTimeout(() => {
      api<Store[]>(`/stores${query.trim() ? `?q=${encodeURIComponent(query.trim())}` : ''}`, { auth: false })
        .then(setStores)
        .catch(() => setStores([]))
    }, 250)
    return () => window.clearTimeout(t)
  }, [query])

  return (
    <div style={{ display: 'grid', gap: 16 }}>
      <h2 className="h-screen" style={{ margin: 0 }}>
        Какой сертификат продаём?
      </h2>
      <label className="search">
        <SearchIcon />
        <input value={query} onChange={(e) => setQuery(e.target.value)} placeholder="Магазин, например, Ozon" autoFocus />
      </label>
      {stores === null ? (
        <Skeleton active />
      ) : (
        <div className="store-grid">
          {stores.map((s) => (
            <button key={s.id} type="button" className="listing-card store-pick" onClick={() => onPick(s)}>
              <StoreLogo store={s} size={40} />
              <div style={{ textAlign: 'left' }}>
                <div style={{ fontWeight: 600 }}>{s.name}</div>
                <div className="secondary">
                  {CATEGORY_LABELS[s.category]} · {s.auto_verification ? 'проверка за секунды' : 'проверка модератором'}
                </div>
              </div>
            </button>
          ))}
        </div>
      )}
    </div>
  )
}

function SellContent() {
  const { me, reloadMe } = useAuth()
  const navigate = useNavigate()
  const [step, setStep] = useState(0)
  const [store, setStore] = useState<Store | null>(null)
  const [code, setCode] = useState('')
  const [pin, setPin] = useState('')
  const [face, setFace] = useState<number | null>(null)
  const [balance, setBalance] = useState<number | null>(null)
  const [expires, setExpires] = useState<Dayjs | null>(dayjs().add(6, 'month'))
  const [price, setPrice] = useState<number | null>(null)
  const [hint, setHint] = useState<PriceHint | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<CreateListingResult | null>(null)
  const [listing, setListing] = useState<MyListing | null>(null)
  const uploads = useUploads('certificate')

  useEffect(() => {
    if (store)
      api<PriceHint>(`/stores/${store.id}/price-hint`)
        .then(setHint)
        .catch(() => setHint(null))
  }, [store])

  useEffect(() => {
    if (!result) return
    let cancelled = false
    ;(async () => {
      for (let i = 0; i < 15 && !cancelled; i++) {
        const page = await api<Page<MyListing>>('/me/listings?limit=100').catch(() => null)
        const found = page?.items.find((l) => l.id === result.id) ?? null
        if (cancelled) return
        setListing(found)
        if (found && (found.status !== 'on_check' || found.manual_check)) return
        await new Promise((r) => setTimeout(r, 1500))
      }
    })()
    return () => {
      cancelled = true
    }
  }, [result])

  const priceK = Math.round((price ?? 0) * 100)
  const balanceK = Math.round((balance ?? 0) * 100)
  const faceK = Math.round((face ?? 0) * 100)
  const rate = (me?.commission_discounts ?? 0) > 0 ? 0.05 : 0.1
  const commission = Math.round((priceK * rate) / 100) * 100
  const chips = useMemo(() => [10, 15, 20].map((p) => ({ p, value: Math.round(((balance ?? 0) * (100 - p)) / 100) })), [balance])

  if (me && !me.phone_verified) {
    return (
      <div style={{ maxWidth: 640, display: 'grid', gap: 16 }}>
        <h1 className="h-screen">Продажа сертификата</h1>
        <Banner tone="warning" title="Подтвердите телефон" text="Продавать и покупать можно только с подтверждённым номером" />
        <Link className="btn btn-primary" to="/phone?next=/sell">
          Подтвердить телефон
        </Link>
      </div>
    )
  }

  if (result) {
    const l = listing
    return (
      <div style={{ maxWidth: 640, display: 'grid', gap: 16 }}>
        <h1 className="h-screen">Продажа сертификата</h1>
        {!l || (l.status === 'on_check' && !l.manual_check) ? (
          <Banner tone="primary" title="Проверяем сертификат через магазин" text="Обычно это занимает несколько секунд" />
        ) : l.status === 'on_check' ? (
          <Banner tone="primary" title="Сертификат на проверке у модератора" text="Проверка занимает до 24 часов. Мы пришлём уведомление" />
        ) : l.status === 'active' ? (
          <Banner tone="trust" title="Сертификат в каталоге!" text={`Проверено через магазин. Вы получите ${rub(l.payout_amount)} после продажи`} />
        ) : l.status === 'draft' ? (
          <Banner
            tone="warning"
            title={`Магазин вернул остаток ${rub(l.api_balance)}`}
            text={`Вы указали ${rub(l.balance)}. Опубликуйте с остатком магазина в разделе «Мои сделки → Объявления»`}
          />
        ) : l.status === 'rejected' ? (
          <Banner tone="danger" title="Сертификат не прошёл проверку" text={l.reject_reason ?? undefined} />
        ) : (
          <Banner tone="neutral" title={`Статус: ${l.status}`} />
        )}
        <div style={{ display: 'flex', gap: 12 }}>
          <Link className="btn btn-primary" to="/deals?tab=listings">
            Мои объявления
          </Link>
          {l?.status === 'active' && (
            <Link className="btn btn-secondary" to={`/listings/${l.id}`}>
              Открыть в каталоге
            </Link>
          )}
        </div>
      </div>
    )
  }

  const nextFromDetails = () => {
    const blank = !code.trim()
    if (blank && uploads.keys.length === 0) return setError('Укажите код или загрузите фото сертификата')
    if (store?.has_pin && !blank && !pin.trim()) return setError(`Для ${store.name} нужен PIN`)
    if (!face || face <= 0) return setError('Укажите номинал')
    if (!balance || balance <= 0 || balance > face) return setError('Остаток должен быть больше нуля и не больше номинала')
    if (!expires) return setError('Укажите срок действия')
    setError(null)
    if (price === null) setPrice(Math.round(balance * 0.85))
    setStep(2)
  }

  const submit = async () => {
    if (priceK <= 0) return setError('Укажите цену')
    if (priceK > balanceK) return setError('Цена не может быть выше остатка')
    if (priceK * 2 < balanceK) return setError('Цена не может быть ниже 50% остатка')
    setBusy(true)
    setError(null)
    try {
      const created = await api<CreateListingResult>('/listings', {
        method: 'POST',
        body: {
          store_id: store!.id,
          code: code.trim() || undefined,
          pin: pin.trim() || undefined,
          file_key: uploads.keys[0],
          face_value: faceK,
          balance: balanceK,
          expires_on: expires!.format('YYYY-MM-DD'),
          price: priceK,
        },
      })
      setResult(created)
    } catch (e) {
      if (e instanceof ApiError && e.code === 'phone_not_verified') navigate('/phone?next=/sell')
      if (e instanceof ApiError && ['duplicate_code', 'code_format', 'code_required', 'pin_required'].includes(e.code)) setStep(1)
      setError(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div style={{ maxWidth: 760 }}>
      <h1 className="h-screen">Продажа сертификата</h1>
      <Steps current={step} style={{ margin: '8px 0 24px' }} items={[{ title: 'Магазин' }, { title: 'Данные сертификата' }, { title: 'Цена' }]} />
      <div className="card" style={{ padding: 24 }}>
        {step === 0 && (
          <StoreStep
            onPick={(s) => {
              setStore(s)
              setStep(1)
            }}
          />
        )}
        {step === 1 && store && (
          <div style={{ display: 'grid', gap: 16 }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
              <StoreLogo store={store} size={40} />
              <div className="subtitle" style={{ flex: 1 }}>
                {store.name}
              </div>
              <Button type="link" onClick={() => setStep(0)}>
                Другой магазин
              </Button>
            </div>
            <Banner tone="primary" title="Код увидит только покупатель" text="После оплаты. До этого он хранится в зашифрованном виде" />
            <div className="form-grid">
              <label>
                <span className="field-label">Код сертификата</span>
                <Input
                  size="large"
                  value={code}
                  onChange={(e) => setCode(e.target.value.toUpperCase())}
                  placeholder={store.name === 'М.Видео' ? 'MV-0000-0000-0000' : 'Как на сертификате'}
                />
              </label>
              {store.has_pin && (
                <label>
                  <span className="field-label">PIN-код</span>
                  <Input.Password size="large" value={pin} onChange={(e) => setPin(e.target.value.replace(/\D/g, '').slice(0, 8))} />
                </label>
              )}
            </div>
            <div>
              <div className="secondary" style={{ marginBottom: 8 }}>
                Или загрузите фото / скриншот сертификата — тогда его проверит модератор
              </div>
              <Upload {...uploads.props} maxCount={1}>
                <Button>Загрузить фото сертификата</Button>
              </Upload>
            </div>
            <div className="form-grid">
              <label>
                <span className="field-label">Номинал, ₽</span>
                <InputNumber
                  size="large"
                  style={{ width: '100%' }}
                  min={1}
                  value={face}
                  onChange={(v) => {
                    if (balance === null || balance === face) setBalance(v)
                    setFace(v)
                  }}
                />
              </label>
              <label>
                <span className="field-label">Остаток, ₽</span>
                <InputNumber size="large" style={{ width: '100%' }} min={1} value={balance} onChange={setBalance} />
              </label>
              <label>
                <span className="field-label">Действует до</span>
                <DatePicker
                  size="large"
                  style={{ width: '100%' }}
                  format="DD.MM.YYYY"
                  value={expires}
                  onChange={setExpires}
                  disabledDate={(d) => d.isBefore(dayjs().add(7, 'day'), 'day')}
                />
              </label>
            </div>
            <div className="secondary">Номинал от 500 до 50 000 ₽, до окончания срока — не меньше 7 дней</div>
            {error && <Alert type="error" showIcon message={error} />}
            <Button type="primary" size="large" disabled={uploads.uploading} onClick={nextFromDetails}>
              Дальше
            </Button>
          </div>
        )}
        {step === 2 && store && (
          <div style={{ display: 'grid', gap: 16 }}>
            <div className="secondary">
              Сертификат {store.name} · остаток {rub(balanceK)}
              {faceK !== balanceK ? ` · номинал ${rub(faceK)}` : ''}
            </div>
            <label>
              <span className="field-label">Цена, ₽</span>
              <InputNumber size="large" style={{ width: '100%' }} min={1} value={price} onChange={setPrice} />
            </label>
            <div style={{ display: 'flex', gap: 8 }}>
              {chips.map(({ p, value }) => (
                <button key={p} type="button" className={`chip${price === value ? ' active' : ''}`} onClick={() => setPrice(value)}>
                  −{p}%
                </button>
              ))}
            </div>
            {hint?.median_discount_percent != null && (
              <Banner
                tone="primary"
                title={`Похожие продаются со скидкой около ${Math.round(hint.median_discount_percent)}%`}
                text={
                  hint.median_days_to_sell != null
                    ? `Обычно уходят за ${Math.max(1, Math.round(hint.median_days_to_sell))} дн. · ${hint.sales_count} продаж за 90 дней`
                    : undefined
                }
              />
            )}
            <div className="card" style={{ background: 'var(--ground)', boxShadow: 'none' }}>
              <div className="fact">
                <span>Цена продажи</span>
                <b>{rub(priceK)}</b>
              </div>
              <div className="fact">
                <span>Комиссия Certify {Math.round(rate * 100)}%</span>
                <b>−{rub(commission)}</b>
              </div>
              <div className="fact" style={{ borderTop: '1px solid var(--line)', paddingTop: 12, marginTop: 4 }}>
                <span style={{ fontWeight: 600, color: 'var(--ink-900)' }}>Вы получите</span>
                <span className="price" style={{ color: 'var(--trust)' }}>
                  {rub(priceK - commission)}
                </span>
              </div>
              <div className="secondary" style={{ marginTop: 8 }}>
                {me?.payout_card_mask ? (
                  `На карту ${me.payout_card_mask}`
                ) : (
                  <>
                    Карта для выплат не привязана — деньги будут ждать, пока вы её не добавите.{' '}
                    <Link to="/profile" onClick={() => reloadMe()}>
                      Привязать в профиле
                    </Link>
                  </>
                )}
              </div>
            </div>
            <div className="secondary">Цена — от 50% до 100% остатка. Деньги придут после того, как покупатель подтвердит код</div>
            {error && <Alert type="error" showIcon message={error} />}
            <div style={{ display: 'flex', gap: 12 }}>
              <Button size="large" onClick={() => setStep(1)}>
                Назад
              </Button>
              <Button type="primary" size="large" loading={busy} onClick={submit} style={{ flex: 1 }}>
                Отправить на проверку
              </Button>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}

export default function SellPage() {
  return (
    <RequireUser>
      <SellContent />
    </RequireUser>
  )
}
