import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Segmented, Table, Tag } from 'antd'
import dayjs from 'dayjs'
import { api, query } from '../../api/client'
import type { DisputeListItem, Page } from '../../api/types'
import StatusTag from '../../components/StatusTag'
import { DISPUTE_REASON, DISPUTE_STATUS, RESOLUTION, dateTime, rub } from '../../utils/format'

const HINTS: Record<string, { label: string; color: string }> = {
  likely_buyer: { label: 'Вероятно, в пользу покупателя', color: 'red' },
  likely_seller: { label: 'Вероятно, в пользу продавца', color: 'green' },
  partial: { label: 'Частичное расхождение', color: 'orange' },
  unavailable: { label: 'API магазина недоступен', color: 'default' },
}

export default function DisputesPage() {
  const navigate = useNavigate()
  const [status, setStatus] = useState<string>('active')
  const [items, setItems] = useState<DisputeListItem[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    setLoading(true)
    api<Page<DisputeListItem>>(`/admin/disputes${query({ status: status === 'active' ? null : status, limit: 100 })}`)
      .then((p) => setItems(status === 'active' ? p.items.filter((d) => d.status !== 'resolved') : p.items))
      .finally(() => setLoading(false))
  }, [status])

  return (
    <div>
      <h1 className="page-title">Споры</h1>
      <Segmented
        value={status}
        onChange={(v) => setStatus(String(v))}
        style={{ marginBottom: 16 }}
        options={[
          { value: 'active', label: 'Активные' },
          { value: 'waiting_seller', label: 'Ждём продавца' },
          { value: 'in_review', label: 'На разборе' },
          { value: 'resolved', label: 'Решённые' },
        ]}
      />
      <Table
        rowKey="id"
        loading={loading}
        dataSource={items}
        pagination={{ pageSize: 20 }}
        onRow={(r) => ({ onClick: () => navigate(`/panel/disputes/${r.id}`), style: { cursor: 'pointer' } })}
        columns={[
          { title: 'Сделка', render: (_, r) => <strong>№ {r.deal_number}</strong> },
          { title: 'Магазин', dataIndex: 'store_name' },
          { title: 'Сумма', render: (_, r) => rub(r.amount) },
          { title: 'Причина', render: (_, r) => DISPUTE_REASON[r.reason] ?? r.reason },
          { title: 'Покупатель → продавец', render: (_, r) => `${r.buyer_name} → ${r.seller_name}` },
          {
            title: 'Подсказка API',
            render: (_, r) => (r.hint && HINTS[r.hint] ? <Tag color={HINTS[r.hint].color}>{HINTS[r.hint].label}</Tag> : <span className="muted">—</span>),
          },
          {
            title: 'Статус',
            render: (_, r) =>
              r.status === 'resolved' ? (
                <span>{RESOLUTION[r.resolution ?? ''] ?? 'Решён'}</span>
              ) : (
                <>
                  <StatusTag map={DISPUTE_STATUS} value={r.status} />
                  {r.status === 'waiting_seller' && (
                    <div className="muted" style={{ fontSize: 12 }}>
                      ответ до {dayjs(r.seller_deadline).format('DD.MM HH:mm')}
                    </div>
                  )}
                </>
              ),
          },
          { title: 'Открыт', render: (_, r) => dateTime(r.created_at) },
        ]}
      />
    </div>
  )
}
