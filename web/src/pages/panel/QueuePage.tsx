import { useCallback, useEffect, useState } from 'react'
import { App, Alert, Button, Checkbox, Descriptions, Drawer, Empty, Input, Select, Space, Table, Tag } from 'antd'
import { api } from '../../api/client'
import type { MyListing, Page, QueueItem } from '../../api/types'
import { StoreLogo } from '../../components/ui'
import { date, dateTime, rub } from '../../utils/format'
import { errorText } from '../../utils/errors'

interface CodeReveal {
  code: string | null
  pin: string | null
  file_url: string | null
  balance_check_url: string | null
}

const REASONS = [
  { value: 'redeemed', label: 'Сертификат уже погашен' },
  { value: 'balance_mismatch', label: 'Остаток не совпадает' },
  { value: 'expired', label: 'Срок истёк или указан неверно' },
  { value: 'not_found', label: 'Сертификат не найден в магазине' },
  { value: 'fraud_suspected', label: 'Подозрение на мошенничество' },
  { value: 'other', label: 'Другое' },
]

export default function QueuePage() {
  const { message } = App.useApp()
  const [items, setItems] = useState<QueueItem[]>([])
  const [loading, setLoading] = useState(true)
  const [current, setCurrent] = useState<QueueItem | null>(null)
  const [code, setCode] = useState<CodeReveal | null>(null)
  const [reason, setReason] = useState<string>()
  const [comment, setComment] = useState('')
  const [escalate, setEscalate] = useState(false)
  const [busy, setBusy] = useState(false)

  const load = useCallback(async () => {
    setLoading(true)
    try {
      const page = await api<Page<QueueItem>>('/admin/verification-queue?limit=100')
      setItems(page.items)
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    load()
  }, [load])

  const open = async (item: QueueItem) => {
    setCode(null)
    setReason(undefined)
    setComment('')
    setEscalate(false)
    try {
      if (!item.taken_by_me) {
        await api(`/admin/listings/${item.listing.id}/take`, { method: 'POST' })
      }
      setCurrent({ ...item, taken_by_me: true })
      load()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  const reveal = async () => {
    if (!current) return
    try {
      setCode(await api<CodeReveal>(`/admin/listings/${current.listing.id}/code`))
    } catch (e) {
      message.error(errorText(e))
    }
  }

  const finish = async (action: 'approve' | 'reject') => {
    if (!current) return
    if (action === 'reject' && !reason) {
      message.warning('Выберите причину отказа')
      return
    }
    setBusy(true)
    try {
      await api<MyListing>(`/admin/listings/${current.listing.id}/${action}`, {
        method: 'POST',
        body: action === 'reject' ? { reason, comment, escalate_to_block: escalate } : undefined,
      })
      message.success(action === 'approve' ? 'Сертификат опубликован в каталоге' : 'Отказ отправлен продавцу')
      setCurrent(null)
      load()
    } catch (e) {
      message.error(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div>
      <h1 className="page-title">Очередь ручной проверки</h1>
      <p className="secondary" style={{ marginTop: -8 }}>
        Сертификаты магазинов без API-интеграции, а также те, где API не ответил вовремя. Взятое в работу объявление закрепляется за вами на 15 минут.
      </p>
      <Table
        rowKey={(r) => r.listing.id}
        loading={loading}
        dataSource={items}
        pagination={false}
        locale={{ emptyText: <Empty description="Очередь пуста" /> }}
        onRow={(r) => ({ onClick: () => open(r), style: { cursor: 'pointer' } })}
        columns={[
          {
            title: 'Магазин',
            render: (_, r) => (
              <Space>
                <StoreLogo store={r.listing.store} size={36} />
                <span style={{ fontWeight: 600 }}>{r.listing.store.name}</span>
              </Space>
            ),
          },
          { title: 'Номинал', render: (_, r) => rub(r.listing.face_value) },
          { title: 'Остаток', render: (_, r) => rub(r.listing.balance) },
          { title: 'Цена', render: (_, r) => rub(r.listing.price) },
          { title: 'Срок', render: (_, r) => date(r.listing.expires_on) },
          { title: 'Продавец', render: (_, r) => `${r.listing.seller.display_name} · ${r.seller_email}` },
          { title: 'Поступило', render: (_, r) => dateTime(r.listing.created_at) },
          {
            title: 'Статус',
            render: (_, r) =>
              r.taken_by_me ? <Tag color="blue">У вас в работе</Tag> : r.taken_by_name ? <Tag>В работе: {r.taken_by_name}</Tag> : <Tag color="green">Свободно</Tag>,
          },
        ]}
      />

      <Drawer title="Проверка сертификата" width={520} open={!!current} onClose={() => setCurrent(null)} destroyOnClose>
        {current && (
          <Space direction="vertical" size="large" style={{ width: '100%' }}>
            <Space>
              <StoreLogo store={current.listing.store} size={48} />
              <div>
                <div className="subtitle">{current.listing.store.name}</div>
                <div className="secondary">Продавец: {current.listing.seller.display_name}</div>
              </div>
            </Space>
            <Descriptions column={1} size="small" bordered>
              <Descriptions.Item label="Номинал">{rub(current.listing.face_value)}</Descriptions.Item>
              <Descriptions.Item label="Заявленный остаток">{rub(current.listing.balance)}</Descriptions.Item>
              <Descriptions.Item label="Цена продажи">{rub(current.listing.price)}</Descriptions.Item>
              <Descriptions.Item label="Действует до">{date(current.listing.expires_on)}</Descriptions.Item>
              {current.listing.api_balance !== null && (
                <Descriptions.Item label="Остаток по API">{rub(current.listing.api_balance)}</Descriptions.Item>
              )}
            </Descriptions>
            {code ? (
              <div>
                {code.code && (
                  <div className="code-box">
                    <span>{code.code}</span>
                    {code.pin && <span className="muted">PIN {code.pin}</span>}
                  </div>
                )}
                {code.file_url && (
                  <a href={code.file_url} target="_blank" rel="noreferrer">
                    Открыть файл сертификата
                  </a>
                )}
                {code.balance_check_url && (
                  <Alert
                    style={{ marginTop: 12 }}
                    type="info"
                    showIcon
                    message={
                      <>
                        Проверьте остаток на сайте магазина:{' '}
                        <a href={code.balance_check_url} target="_blank" rel="noreferrer">
                          {code.balance_check_url}
                        </a>
                      </>
                    }
                  />
                )}
                <div className="muted" style={{ fontSize: 12, marginTop: 8 }}>
                  Просмотр кода записан в журнал аудита
                </div>
              </div>
            ) : (
              <Button onClick={reveal} block>
                Показать код для проверки
              </Button>
            )}
            <Button type="primary" block size="large" loading={busy} onClick={() => finish('approve')}>
              Код действителен — опубликовать
            </Button>
            <div className="card" style={{ boxShadow: 'none', border: '1px solid var(--line)' }}>
              <div style={{ fontWeight: 600, marginBottom: 8 }}>Отклонить</div>
              <Select placeholder="Причина" options={REASONS} value={reason} onChange={setReason} style={{ width: '100%', marginBottom: 8 }} />
              <Input.TextArea placeholder="Комментарий для продавца" rows={2} value={comment} onChange={(e) => setComment(e.target.value)} />
              <Checkbox checked={escalate} onChange={(e) => setEscalate(e.target.checked)} style={{ margin: '8px 0' }}>
                Передать на рассмотрение блокировки продавца
              </Checkbox>
              <Button danger block loading={busy} onClick={() => finish('reject')}>
                Отклонить
              </Button>
            </div>
          </Space>
        )}
      </Drawer>
    </div>
  )
}
