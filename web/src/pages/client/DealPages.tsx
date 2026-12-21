import { useCallback, useEffect, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Alert, App, Button, Input, InputNumber, Modal, Radio, Rate, Skeleton, Spin, Tabs, Upload } from 'antd'
import type { UploadFile } from 'antd'
import { api } from '../../api/client'
import { uploadFile } from '../../api/upload'
import type { CodeView, Deal, Dispute, MyListing, Page } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import StatusTag from '../../components/StatusTag'
import { StoreLogo } from '../../components/ui'
import { errorText } from '../../utils/errors'
import { DEAL_STATUS, DISPUTE_REASON, DISPUTE_STATUS, LISTING_STATUS, RESOLUTION, date, dateTime, rub } from '../../utils/format'
import { Banner, RequireUser, timeLeft, useNow } from './shared'

const PAYMENT_KEY = 'certify_payment_deal'

export function goToPayment(dealId: string, url: string) {
  sessionStorage.setItem(PAYMENT_KEY, dealId)
  window.location.assign(url)
}

export function paymentReturnUrl() {
  return `${window.location.origin}/payment-return`
}

export function PaymentReturnPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  useEffect(() => {
    const dealId = sessionStorage.getItem(PAYMENT_KEY)
    sessionStorage.removeItem(PAYMENT_KEY)
    const result = params.get('result') ?? ''
    navigate(dealId ? `/deals/${dealId}?result=${encodeURIComponent(result)}` : '/deals', { replace: true })
  }, [navigate, params])
  return <Spin size="large" style={{ display: 'block', margin: '80px auto' }} />
}

function proportionalPrice(listing: MyListing) {
  const balance = listing.api_balance ?? listing.balance
  return Math.floor((listing.price * balance) / Math.max(listing.balance, 1) / 100) * 100
}

const PAYOUT_STATUS: Record<string, string> = { pending: 'готовится', sent: 'отправлена', succeeded: 'зачислена', failed: 'не прошла, повторим' }

function DealRow({ deal }: { deal: Deal }) {
  return (
    <Link to={`/deals/${deal.id}`} className="listing-card" style={{ display: 'flex', gap: 14, alignItems: 'center' }}>
      <StoreLogo store={deal.listing.store} size={44} />
      <div style={{ flex: 1, minWidth: 0 }}>
        <div style={{ fontWeight: 600 }}>
          № {deal.number} · {deal.listing.store.name}
        </div>
        <div className="secondary">
          {rub(deal.amount)} · {dateTime(deal.created_at)}
          {deal.counterparty ? ` · ${deal.role === 'buyer' ? 'продавец' : 'покупатель'} ${deal.counterparty.display_name}` : ''}
        </div>
      </div>
      <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap', justifyContent: 'flex-end' }}>
        <StatusTag map={DEAL_STATUS} value={deal.status} />
        {deal.status === 'disputed' && <StatusTag map={DISPUTE_STATUS} value={deal.dispute_status} />}
      </div>
    </Link>
  )
}

function ListingRow({ listing, onChanged }: { listing: MyListing; onChanged: () => void }) {
  const { message } = App.useApp()
  const [editing, setEditing] = useState(false)
  const [price, setPrice] = useState<number | null>(listing.price / 100)

  const act = async (work: () => Promise<unknown>, done: string) => {
    try {
      await work()
      message.success(done)
      onChanged()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  return (
    <div className="card">
      <div style={{ display: 'flex', gap: 14, alignItems: 'center' }}>
        <StoreLogo store={listing.store} size={44} />
        <div style={{ flex: 1, minWidth: 0 }}>
          <div style={{ fontWeight: 600 }}>{listing.store.name}</div>
          <div className="secondary">
            Остаток {rub(listing.balance)} · до {date(listing.expires_on)}
            {listing.status === 'active' ? ` · ${listing.views_count} просмотров` : ''}
          </div>
        </div>
        <div style={{ textAlign: 'right' }}>
          <div className="subtitle">{rub(listing.price)}</div>
          <StatusTag map={LISTING_STATUS} value={listing.status} />
        </div>
      </div>
      <div style={{ display: 'grid', gap: 8, marginTop: 12 }}>
        {listing.payout_amount != null && ['active', 'reserved', 'on_check', 'draft'].includes(listing.status) && (
          <div className="secondary" style={{ color: 'var(--trust)' }}>
            Вы получите {rub(listing.payout_amount)} после продажи (комиссия {rub(listing.commission)})
          </div>
        )}
        {listing.status === 'on_check' && (
          <div className="secondary">
            {listing.manual_check ? 'Проверяет модератор — обычно до 24 часов' : 'Проверяем через API магазина — несколько секунд'}
          </div>
        )}
        {listing.status === 'rejected' && listing.reject_reason && <Banner tone="danger" title="Не прошёл проверку" text={listing.reject_reason} />}
        {listing.status === 'draft' && listing.api_balance != null && (
          <Banner
            tone="warning"
            title={`Магазин вернул другой остаток: ${rub(listing.api_balance)}`}
            text="Опубликуйте с этим остатком или снимите объявление"
            extra={
              <Button
                type="primary"
                onClick={() =>
                  act(() => api(`/listings/${listing.id}/accept-balance`, { method: 'POST', body: { price: proportionalPrice(listing) } }), 'Опубликовано')
                }
              >
                Опубликовать за {rub(proportionalPrice(listing))}
              </Button>
            }
          />
        )}
        {(listing.status === 'active' || listing.status === 'draft') && (
          <div style={{ display: 'flex', gap: 8 }}>
            {listing.status === 'active' && <Button onClick={() => setEditing(true)}>Изменить цену</Button>}
            <Button
              danger
              onClick={() =>
                Modal.confirm({
                  title: 'Снять сертификат с продажи?',
                  okText: 'Снять',
                  cancelText: 'Отмена',
                  onOk: () => act(() => api(`/listings/${listing.id}/withdraw`, { method: 'POST' }), 'Объявление снято'),
                })
              }
            >
              Снять с продажи
            </Button>
          </div>
        )}
      </div>
      <Modal
        open={editing}
        title="Новая цена"
        okText="Сохранить"
        cancelText="Отмена"
        onCancel={() => setEditing(false)}
        onOk={() =>
          act(() => api(`/listings/${listing.id}`, { method: 'PATCH', body: { price: Math.round((price ?? 0) * 100) } }), 'Цена изменена').then(() =>
            setEditing(false),
          )
        }
      >
        <InputNumber style={{ width: '100%' }} size="large" min={1} value={price} onChange={setPrice} addonAfter="₽" />
        <div className="secondary" style={{ marginTop: 8 }}>
          От 50% до 100% остатка ({rub(listing.balance)})
        </div>
      </Modal>
    </div>
  )
}

function DealsContent() {
  const [params, setParams] = useSearchParams()
  const tab = params.get('tab') ?? 'buyer'
  const [deals, setDeals] = useState<Deal[] | null>(null)
  const [listings, setListings] = useState<MyListing[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [version, setVersion] = useState(0)

  useEffect(() => {
    setError(null)
    if (tab === 'listings') {
      setListings(null)
      api<Page<MyListing>>('/me/listings?limit=100')
        .then((p) => setListings(p.items))
        .catch((e) => setError(errorText(e)))
    } else {
      setDeals(null)
      api<Page<Deal>>(`/me/deals?role=${tab}&limit=100`)
        .then((p) => setDeals(p.items))
        .catch((e) => setError(errorText(e)))
    }
  }, [tab, version])

  const empty = (title: string, text: string, action?: React.ReactNode) => (
    <div className="card" style={{ textAlign: 'center', padding: 40 }}>
      <div className="subtitle">{title}</div>
      <p className="secondary">{text}</p>
      {action}
    </div>
  )

  return (
    <div style={{ maxWidth: 860 }}>
      <h1 className="h-screen">Мои сделки</h1>
      <Tabs
        activeKey={tab}
        onChange={(key) => setParams({ tab: key })}
        items={[
          { key: 'buyer', label: 'Покупки' },
          { key: 'seller', label: 'Продажи' },
          { key: 'listings', label: 'Объявления' },
        ]}
      />
      {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
      {tab === 'listings' ? (
        listings === null ? (
          <Skeleton active />
        ) : listings.length === 0 ? (
          empty(
            'Объявлений нет',
            'Выставите сертификат на продажу',
            <Link className="btn btn-primary" to="/sell">
              Продать сертификат
            </Link>,
          )
        ) : (
          <div style={{ display: 'grid', gap: 12 }}>
            {listings.map((l) => (
              <ListingRow key={l.id} listing={l} onChanged={() => setVersion((v) => v + 1)} />
            ))}
          </div>
        )
      ) : deals === null ? (
        <Skeleton active />
      ) : deals.length === 0 ? (
        tab === 'buyer' ? (
          empty(
            'Покупок пока нет',
            'Выберите сертификат в каталоге — деньги будут удерживаться до проверки кода',
            <Link className="btn btn-primary" to="/">
              В каталог
            </Link>,
          )
        ) : (
          empty('Продаж пока нет', 'Когда ваш сертификат купят, сделка появится здесь')
        )
      ) : (
        <div style={{ display: 'grid', gap: 12 }}>
          {deals.map((d) => (
            <DealRow key={d.id} deal={d} />
          ))}
        </div>
      )}
    </div>
  )
}

export function DealsPage() {
  return (
    <RequireUser>
      <DealsContent />
    </RequireUser>
  )
}

function CodeBlock({ dealId, revealed }: { dealId: string; revealed: boolean }) {
  const { message } = App.useApp()
  const [code, setCode] = useState<CodeView | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(async () => {
    setLoading(true)
    try {
      setCode(await api<CodeView>(`/deals/${dealId}/code`))
    } catch (e) {
      setError(errorText(e))
    } finally {
      setLoading(false)
    }
  }, [dealId])

  useEffect(() => {
    if (revealed) load()
  }, [revealed, load])

  return (
    <div className="card">
      <div className="caption" style={{ marginBottom: 8 }}>
        Код сертификата
      </div>
      {error && <Alert type="error" showIcon message={error} />}
      {!code ? (
        <Button type="primary" size="large" loading={loading} onClick={load} block>
          Показать код
        </Button>
      ) : (
        <div style={{ display: 'grid', gap: 10 }}>
          {code.code && (
            <div className="code-box">
              <span>{code.code}</span>
              <Button
                type="link"
                onClick={() => {
                  navigator.clipboard?.writeText(code.code ?? '')
                  message.success('Код скопирован')
                }}
              >
                Копировать
              </Button>
            </div>
          )}
          {code.pin && (
            <div style={{ display: 'flex', justifyContent: 'space-between' }}>
              <span className="secondary">PIN</span>
              <span className="code-secret">{code.pin}</span>
            </div>
          )}
          {code.file_url && (
            <a href={code.file_url} target="_blank" rel="noreferrer">
              Открыть файл сертификата
            </a>
          )}
          <div className="secondary">Каждый просмотр кода записывается в журнал — это защищает и вас, и продавца.</div>
        </div>
      )}
    </div>
  )
}

function ReviewModal({ dealId, open, onClose, onDone }: { dealId: string; open: boolean; onClose: () => void; onDone: () => void }) {
  const { message } = App.useApp()
  const [score, setScore] = useState(5)
  const [text, setText] = useState('')
  const [loading, setLoading] = useState(false)
  return (
    <Modal
      open={open}
      title="Как прошла сделка?"
      okText="Отправить отзыв"
      cancelText="Отмена"
      confirmLoading={loading}
      onCancel={onClose}
      onOk={async () => {
        setLoading(true)
        try {
          await api(`/deals/${dealId}/review`, { method: 'POST', body: { score, text } })
          message.success('Спасибо за отзыв!')
          onDone()
        } catch (e) {
          message.error(errorText(e))
        } finally {
          setLoading(false)
        }
      }}
    >
      <Rate value={score} onChange={setScore} style={{ fontSize: 32 }} />
      <Input.TextArea rows={4} style={{ marginTop: 16 }} placeholder="Комментарий" value={text} onChange={(e) => setText(e.target.value)} />
      <div className="secondary" style={{ marginTop: 8 }}>
        Не указывайте телефоны и ссылки — такие отзывы уходят на модерацию
      </div>
    </Modal>
  )
}

function DealContent() {
  const { id = '' } = useParams()
  const [params, setParams] = useSearchParams()
  const { reloadMe } = useAuth()
  const { message } = App.useApp()
  const now = useNow()
  const [deal, setDeal] = useState<Deal | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [waiting, setWaiting] = useState(false)
  const [reviewOpen, setReviewOpen] = useState(false)
  const result = params.get('result')

  const load = useCallback(async () => {
    try {
      const d = await api<Deal>(`/deals/${id}`)
      setDeal(d)
      return d
    } catch (e) {
      setError(errorText(e))
      return null
    }
  }, [id])

  useEffect(() => {
    let cancelled = false
    ;(async () => {
      if (result === 'success') {
        setWaiting(true)
        for (let i = 0; i < 12 && !cancelled; i++) {
          const d = await load()
          if (!d || d.status !== 'reserved') break
          await new Promise((r) => setTimeout(r, 700))
        }
        if (!cancelled) setWaiting(false)
        reloadMe()
      } else {
        await load()
      }
    })()
    return () => {
      cancelled = true
    }
  }, [load, result, reloadMe])

  const pay = async () => {
    if (!deal) return
    setBusy(true)
    try {
      let d = deal
      if (!d.payment?.confirmation_url || d.payment.status === 'failed') {
        d = await api<Deal>(`/deals/${id}/pay`, { method: 'POST', body: { return_url: paymentReturnUrl() } })
      }
      if (d.payment?.confirmation_url) goToPayment(id, d.payment.confirmation_url)
    } catch (e) {
      message.error(errorText(e))
      setBusy(false)
    }
  }

  const act = async (path: string, done: string, headers?: Record<string, string>) => {
    setBusy(true)
    try {
      setDeal(await api<Deal>(path, { method: 'POST', headers }))
      setParams({})
      message.success(done)
    } catch (e) {
      message.error(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  if (error && !deal) return <Alert type="error" showIcon message={error} />
  if (!deal) return <Skeleton active paragraph={{ rows: 8 }} />

  const d = deal
  const buyer = d.role === 'buyer'
  const declined = buyer && d.status === 'reserved' && (d.payment?.status === 'failed' || result === 'declined')

  return (
    <div style={{ maxWidth: 860 }}>
      <Link to={`/deals?tab=${buyer ? 'buyer' : 'seller'}`} className="secondary" style={{ textDecoration: 'none' }}>
        ← Мои сделки
      </Link>
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, margin: '12px 0 16px' }}>
        <h1 className="h-screen" style={{ margin: 0, flex: 1 }}>
          Сделка № {d.number}
        </h1>
        <StatusTag map={DEAL_STATUS} value={d.status} />
      </div>
      <div className="deal-layout">
        <div style={{ display: 'grid', gap: 16 }}>
          <div className="card" style={{ display: 'flex', gap: 14, alignItems: 'center' }}>
            <StoreLogo store={d.listing.store} size={56} />
            <div>
              <div className="subtitle">Сертификат {d.listing.store.name}</div>
              <div className="secondary">
                Номинал {rub(d.listing.face_value)} · остаток {rub(d.listing.balance)} · до {date(d.listing.expires_on)}
              </div>
            </div>
          </div>

          {waiting && <Banner tone="primary" title="Подтверждаем оплату…" text="Обычно это пара секунд" extra={<Spin />} />}

          {buyer && d.status === 'reserved' && !waiting && (
            <>
              {declined && <Banner tone="danger" title="Банк отклонил оплату" text="Бронь сохранена — попробуйте ещё раз" />}
              <Banner
                tone="primary"
                title="Сертификат забронирован за вами"
                text={`Оплатите ${rub(d.amount)} до окончания брони — иначе сертификат вернётся в каталог`}
                extra={<span className="price">{timeLeft(d.reserved_until, now)}</span>}
              />
            </>
          )}

          {buyer && d.status === 'paid' && (
            <>
              <Banner
                tone="trust"
                title={`${rub(d.amount)} удерживаются до проверки`}
                text="Продавец получит деньги, когда вы подтвердите, что код сработал"
                extra={<span className="price">{timeLeft(d.confirm_deadline, now)}</span>}
              />
              <CodeBlock dealId={d.id} revealed={d.code_revealed_at !== null} />
              <div className="card">
                <div className="subtitle" style={{ marginBottom: 12 }}>
                  Что сделать сейчас
                </div>
                <ol className="steps-list">
                  {[
                    `Проверьте баланс на сайте или в магазине ${d.listing.store.name}`,
                    'Если всё в порядке — нажмите «Код сработал»',
                    'Если код не принимают — откройте спор, деньги останутся замороженными',
                  ].map((t, i) => (
                    <li key={t}>
                      <span className="step-num">{i + 1}</span>
                      <span>{t}</span>
                    </li>
                  ))}
                </ol>
                <div className="secondary" style={{ marginTop: 12 }}>
                  Без ответа до {dateTime(d.confirm_deadline)} сделка завершится автоматически
                </div>
              </div>
            </>
          )}

          {buyer && ['disputed', 'completed'].includes(d.status) && <CodeBlock dealId={d.id} revealed={d.code_revealed_at !== null} />}

          {d.status === 'disputed' && (
            <Banner
              tone="danger"
              title={buyer ? 'Открыт спор' : 'Покупатель открыл спор'}
              text={buyer ? 'Деньги заморожены до решения модератора' : 'Ответьте с доказательствами, иначе спор решится без вас'}
            />
          )}
          {d.status === 'completed' && (
            <Banner
              tone="trust"
              title="Сделка завершена"
              text={
                buyer
                  ? d.completion_type === 'auto'
                    ? 'Завершена автоматически по истечении срока проверки'
                    : 'Спасибо за покупку!'
                  : `Выплата ${rub(d.payout_amount)}: ${PAYOUT_STATUS[d.payout_status ?? ''] ?? 'готовится'}`
              }
            />
          )}
          {d.status === 'refunded' && <Banner tone="warning" title={buyer ? 'Деньги возвращены' : 'Деньги возвращены покупателю'} text="По решению спора" />}
          {d.status === 'cancelled' && <Banner tone="neutral" title="Бронь снята" text="Сертификат вернулся в каталог" />}
          {!buyer && d.status === 'reserved' && <Banner tone="neutral" title="Покупатель оплачивает" text={`Бронь до ${dateTime(d.reserved_until)}`} />}
          {!buyer && d.status === 'paid' && (
            <Banner
              tone="trust"
              title="Оплата получена и удерживается"
              text={`Покупатель проверяет код до ${dateTime(d.confirm_deadline)}. После подтверждения вы получите ${rub(d.payout_amount)}`}
            />
          )}
        </div>

        <aside style={{ display: 'grid', gap: 16, alignContent: 'start' }}>
          <div className="card">
            <div className="fact">
              <span>Сумма</span>
              <b>{rub(d.amount)}</b>
            </div>
            {!buyer && (
              <>
                <div className="fact">
                  <span>Комиссия Certify</span>
                  <b>{rub(d.commission)}</b>
                </div>
                <div className="fact">
                  <span>Вам к выплате</span>
                  <b>{rub(d.payout_amount)}</b>
                </div>
              </>
            )}
            <div className="fact">
              <span>{buyer ? 'Продавец' : 'Покупатель'}</span>
              <b>{d.counterparty ? <Link to={`/users/${d.counterparty.id}`}>{d.counterparty.display_name}</Link> : '—'}</b>
            </div>
            <div className="fact">
              <span>Создана</span>
              <b>{dateTime(d.created_at)}</b>
            </div>
            {d.code_revealed_at && (
              <div className="fact">
                <span>Код выдан</span>
                <b>{dateTime(d.code_revealed_at)}</b>
              </div>
            )}
            {d.completed_at && (
              <div className="fact">
                <span>Завершена</span>
                <b>{dateTime(d.completed_at)}</b>
              </div>
            )}
          </div>

          <div style={{ display: 'grid', gap: 10 }}>
            {buyer && d.status === 'reserved' && !waiting && (
              <>
                <Button type="primary" size="large" block loading={busy} onClick={pay}>
                  {declined ? 'Оплатить ещё раз' : `Оплатить ${rub(d.amount)}`}
                </Button>
                <Button size="large" block danger disabled={busy} onClick={() => act(`/deals/${d.id}/cancel`, 'Бронь отменена')}>
                  Отменить бронь
                </Button>
              </>
            )}
            {buyer && d.status === 'paid' && (
              <>
                <Button
                  type="primary"
                  size="large"
                  block
                  style={{ background: 'var(--trust)' }}
                  loading={busy}
                  onClick={() =>
                    Modal.confirm({
                      title: 'Код сработал?',
                      content: 'Продавец сразу получит деньги. Открыть спор после подтверждения будет нельзя.',
                      okText: 'Да, подтверждаю',
                      cancelText: 'Отмена',
                      onOk: () => act(`/deals/${d.id}/confirm`, 'Сделка завершена', { 'Idempotency-Key': crypto.randomUUID() }),
                    })
                  }
                >
                  Код сработал
                </Button>
                <Link to={`/deals/${d.id}/dispute`} className="btn btn-secondary" style={{ color: 'var(--danger)', borderColor: 'var(--danger)' }}>
                  Код не сработал — открыть спор
                </Link>
              </>
            )}
            {d.dispute_id && (
              <Link to={`/disputes/${d.dispute_id}`} className="btn btn-secondary">
                {d.status === 'disputed' ? (buyer ? 'Перейти к спору' : 'Ответить в споре') : 'История спора'}
              </Link>
            )}
            {d.can_review && !d.review_left && ['completed', 'refunded'].includes(d.status) && (
              <Button type="primary" size="large" block onClick={() => setReviewOpen(true)}>
                Оставить отзыв
              </Button>
            )}
          </div>
        </aside>
      </div>
      <ReviewModal
        dealId={d.id}
        open={reviewOpen}
        onClose={() => setReviewOpen(false)}
        onDone={() => {
          setReviewOpen(false)
          load()
        }}
      />
    </div>
  )
}

export function DealPage() {
  return (
    <RequireUser>
      <DealContent />
    </RequireUser>
  )
}

export function useUploads(purpose: 'certificate' | 'dispute') {
  const [files, setFiles] = useState<UploadFile[]>([])
  const keys = files.filter((f) => f.status === 'done' && f.response).map((f) => f.response as string)
  const uploading = files.some((f) => f.status === 'uploading')
  const props = {
    fileList: files,
    accept: 'image/jpeg,image/png,application/pdf',
    listType: 'picture' as const,
    onChange: ({ fileList }: { fileList: UploadFile[] }) => setFiles(fileList),
    customRequest: async ({ file, onSuccess, onError }: { file: unknown; onSuccess?: (body: unknown) => void; onError?: (e: Error) => void }) => {
      try {
        onSuccess?.(await uploadFile(purpose, file as File))
      } catch (e) {
        onError?.(e instanceof Error ? e : new Error('upload'))
      }
    },
  }
  return { props, keys, uploading, reset: () => setFiles([]) }
}

function OpenDisputeContent() {
  const { id = '' } = useParams()
  const navigate = useNavigate()
  const [reason, setReason] = useState('redeemed')
  const [comment, setComment] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const uploads = useUploads('dispute')

  const submit = async () => {
    setBusy(true)
    setError(null)
    try {
      const dispute = await api<Dispute>(`/deals/${id}/dispute`, {
        method: 'POST',
        body: { reason, comment, attachment_keys: uploads.keys },
      })
      navigate(`/disputes/${dispute.id}`, { replace: true })
    } catch (e) {
      setError(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div style={{ maxWidth: 640 }}>
      <Link to={`/deals/${id}`} className="secondary" style={{ textDecoration: 'none' }}>
        ← К сделке
      </Link>
      <h1 className="h-screen" style={{ margin: '12px 0 16px' }}>
        Открыть спор
      </h1>
      <div className="card" style={{ display: 'grid', gap: 16 }}>
        <Banner tone="primary" title="Деньги остаются замороженными" text="Мы запросим магазин и рассмотрим спор. У продавца 48 часов на ответ." />
        <div>
          <div className="subtitle" style={{ marginBottom: 8 }}>
            Что случилось?
          </div>
          <Radio.Group value={reason} onChange={(e) => setReason(e.target.value)} style={{ display: 'grid', gap: 8 }}>
            {Object.entries(DISPUTE_REASON).map(([key, label]) => (
              <Radio key={key} value={key}>
                {label}
              </Radio>
            ))}
          </Radio.Group>
        </div>
        <div>
          <div className="subtitle" style={{ marginBottom: 8 }}>
            Опишите ситуацию
          </div>
          <Input.TextArea
            rows={4}
            value={comment}
            onChange={(e) => setComment(e.target.value)}
            placeholder="Например: на кассе сказали, что код уже использован"
          />
        </div>
        <Upload {...uploads.props}>
          <Button>Прикрепить скриншот или фото чека</Button>
        </Upload>
        {error && <Alert type="error" showIcon message={error} />}
        <Button type="primary" danger size="large" loading={busy} disabled={!comment.trim() || uploads.uploading} onClick={submit}>
          Открыть спор
        </Button>
      </div>
    </div>
  )
}

export function OpenDisputePage() {
  return (
    <RequireUser>
      <OpenDisputeContent />
    </RequireUser>
  )
}

function DisputeContent() {
  const { id = '' } = useParams()
  const [dispute, setDispute] = useState<Dispute | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [text, setText] = useState('')
  const [busy, setBusy] = useState(false)
  const uploads = useUploads('dispute')

  const load = useCallback(() => {
    api<Dispute>(`/disputes/${id}`)
      .then(setDispute)
      .catch((e) => setError(errorText(e)))
  }, [id])

  useEffect(load, [load])

  if (error && !dispute) return <Alert type="error" showIcon message={error} />
  if (!dispute) return <Skeleton active />

  const send = async () => {
    setBusy(true)
    try {
      await api(`/disputes/${id}/messages`, { method: 'POST', body: { text, attachment_keys: uploads.keys } })
      setText('')
      uploads.reset()
      load()
    } catch (e) {
      setError(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  const check = dispute.store_check_result

  return (
    <div style={{ maxWidth: 760 }}>
      <Link to={`/deals/${dispute.deal_id}`} className="secondary" style={{ textDecoration: 'none' }}>
        ← К сделке № {dispute.deal_number}
      </Link>
      <div style={{ display: 'flex', alignItems: 'center', gap: 12, margin: '12px 0 16px' }}>
        <h1 className="h-screen" style={{ margin: 0, flex: 1 }}>
          Спор по сделке № {dispute.deal_number}
        </h1>
        <StatusTag map={DISPUTE_STATUS} value={dispute.status} />
      </div>
      <div style={{ display: 'grid', gap: 16 }}>
        <div className="secondary">Причина: {DISPUTE_REASON[dispute.reason] ?? dispute.reason}</div>
        {dispute.status === 'resolved' && (
          <Banner
            tone="trust"
            title={RESOLUTION[dispute.resolution ?? ''] ?? 'Спор решён'}
            text={[dispute.refund_amount != null ? `Возврат ${rub(dispute.refund_amount)}` : null, dispute.resolution_text].filter(Boolean).join(' · ')}
          />
        )}
        {dispute.status === 'waiting_seller' && <Banner tone="warning" title="Ждём ответа продавца" text={`до ${dateTime(dispute.seller_deadline)}`} />}
        {check?.hint_text && <Banner tone="primary" title="Ответ магазина" text={check.hint_text} />}
        <div className="card chat">
          {dispute.messages.map((m) => (
            <div key={m.id} className={`bubble ${m.author_role === 'system' ? 'moderator' : m.author_role}`}>
              <div className="caption">
                {m.author_name} · {dateTime(m.created_at)}
              </div>
              <div style={{ whiteSpace: 'pre-wrap' }}>{m.text}</div>
              {m.attachments.map((url, i) => (
                <div key={url}>
                  <a href={url} target="_blank" rel="noreferrer">
                    Вложение {i + 1}
                  </a>
                </div>
              ))}
            </div>
          ))}
        </div>
        {dispute.status !== 'resolved' && (
          <div className="card" style={{ display: 'grid', gap: 12 }}>
            <Input.TextArea rows={3} value={text} onChange={(e) => setText(e.target.value)} placeholder="Сообщение модератору и второй стороне" />
            <Upload {...uploads.props}>
              <Button>Прикрепить файл</Button>
            </Upload>
            {error && <Alert type="error" showIcon message={error} />}
            <Button type="primary" size="large" loading={busy} disabled={!text.trim() || uploads.uploading} onClick={send}>
              Отправить
            </Button>
          </div>
        )}
      </div>
    </div>
  )
}

export function DisputePage() {
  return (
    <RequireUser>
      <DisputeContent />
    </RequireUser>
  )
}
