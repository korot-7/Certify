import { useCallback, useEffect, useState } from 'react'
import { Button, Input, Select, Space, Table } from 'antd'
import { api, query } from '../../api/client'
import type { AuditEntry, Page } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import { ACTION_LABELS, dateTime } from '../../utils/format'

const ENTITY_TYPES = [
  { value: 'listing', label: 'Объявления' },
  { value: 'deal', label: 'Сделки' },
  { value: 'dispute', label: 'Споры' },
  { value: 'user', label: 'Пользователи' },
  { value: 'payout', label: 'Выплаты' },
  { value: 'store', label: 'Магазины' },
  { value: 'settings', label: 'Настройки' },
]

export default function AuditPage() {
  const { me } = useAuth()
  const [entityType, setEntityType] = useState<string>()
  const [action, setAction] = useState('')
  const [items, setItems] = useState<AuditEntry[]>([])
  const [cursor, setCursor] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)

  const load = useCallback(
    async (next?: string | null) => {
      setLoading(true)
      try {
        const page = await api<Page<AuditEntry>>(`/admin/audit-log${query({ entity_type: entityType, action: action.trim(), limit: 50, cursor: next })}`)
        setItems((prev) => (next ? [...prev, ...page.items] : page.items))
        setCursor(page.next_cursor)
      } finally {
        setLoading(false)
      }
    },
    [entityType, action],
  )

  useEffect(() => {
    const t = setTimeout(() => load(null), 250)
    return () => clearTimeout(t)
  }, [load])

  return (
    <div>
      <h1 className="page-title">{me?.role === 'moderator' ? 'Мои действия' : 'Журнал аудита'}</h1>
      <p className="secondary" style={{ marginTop: -8 }}>
        Неизменяемый журнал: записи нельзя отредактировать или удалить даже из базы данных под ролью приложения.
      </p>
      <Space style={{ marginBottom: 16 }} wrap>
        <Select allowClear placeholder="Объект" options={ENTITY_TYPES} value={entityType} onChange={setEntityType} style={{ width: 200 }} />
        <Input placeholder="Действие, например dispute." value={action} onChange={(e) => setAction(e.target.value)} style={{ width: 260 }} allowClear />
      </Space>
      <Table
        rowKey="id"
        loading={loading && items.length === 0}
        dataSource={items}
        pagination={false}
        columns={[
          { title: 'Время', width: 160, render: (_, r) => dateTime(r.at) },
          { title: 'Кто', render: (_, r) => <div>{r.actor_name}{r.actor_email && <div className="muted" style={{ fontSize: 12 }}>{r.actor_email}</div>}</div> },
          { title: 'Действие', render: (_, r) => <div>{ACTION_LABELS[r.action] ?? r.action}<div className="muted" style={{ fontSize: 12 }}>{r.action}</div></div> },
          { title: 'Объект', render: (_, r) => <span className="muted" style={{ fontSize: 12 }}>{r.entity_type} {r.entity_id ? r.entity_id.slice(0, 8) : ''}</span> },
          {
            title: 'Детали',
            render: (_, r) =>
              Object.keys(r.details ?? {}).length ? (
                <code style={{ fontSize: 12, whiteSpace: 'pre-wrap', wordBreak: 'break-all' }}>{JSON.stringify(r.details)}</code>
              ) : null,
          },
        ]}
      />
      {cursor && (
        <div style={{ textAlign: 'center', marginTop: 16 }}>
          <Button loading={loading} onClick={() => load(cursor)}>
            Показать ещё
          </Button>
        </div>
      )}
    </div>
  )
}
