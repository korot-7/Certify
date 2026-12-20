import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Input, Select, Space, Table, Tag } from 'antd'
import { api, query } from '../../api/client'
import type { AdminUser } from '../../api/types'
import StatusTag from '../../components/StatusTag'
import { ROLE_LABELS, USER_STATUS, date } from '../../utils/format'

export default function UsersPage() {
  const navigate = useNavigate()
  const [q, setQ] = useState('')
  const [role, setRole] = useState<string>()
  const [status, setStatus] = useState<string>()
  const [items, setItems] = useState<AdminUser[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    const t = setTimeout(() => {
      setLoading(true)
      api<AdminUser[]>(`/admin/users${query({ q: q.trim(), role, status })}`)
        .then(setItems)
        .finally(() => setLoading(false))
    }, 250)
    return () => clearTimeout(t)
  }, [q, role, status])

  return (
    <div>
      <h1 className="page-title">Пользователи</h1>
      <Space style={{ marginBottom: 16 }} wrap>
        <Input.Search placeholder="E-mail, телефон или имя" allowClear value={q} onChange={(e) => setQ(e.target.value)} style={{ width: 320 }} />
        <Select
          allowClear
          placeholder="Роль"
          value={role}
          onChange={setRole}
          style={{ width: 180 }}
          options={Object.entries(ROLE_LABELS).map(([value, label]) => ({ value, label }))}
        />
        <Select
          allowClear
          placeholder="Статус"
          value={status}
          onChange={setStatus}
          style={{ width: 180 }}
          options={Object.entries(USER_STATUS).map(([value, v]) => ({ value, label: v.label }))}
        />
      </Space>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={items}
        pagination={{ pageSize: 20 }}
        onRow={(r) => ({ onClick: () => navigate(`/panel/users/${r.id}`), style: { cursor: 'pointer' } })}
        columns={[
          { title: 'Имя', render: (_, r) => <strong>{r.display_name}</strong> },
          { title: 'E-mail', dataIndex: 'email' },
          { title: 'Телефон', render: (_, r) => (r.phone ? `${r.phone}${r.phone_verified ? ' ✓' : ''}` : <span className="muted">—</span>) },
          { title: 'Роль', render: (_, r) => ROLE_LABELS[r.role] },
          { title: 'Рейтинг', render: (_, r) => (r.rating ? `★ ${r.rating.toFixed(1)} (${r.reviews_count})` : '—') },
          {
            title: 'Проигранные споры',
            render: (_, r) => (
              <Space>
                {r.disputes_lost}
                {r.listings_hidden && <Tag color="red">Объявления скрыты</Tag>}
              </Space>
            ),
          },
          { title: 'Статус', render: (_, r) => <StatusTag map={USER_STATUS} value={r.status} /> },
          { title: 'Регистрация', render: (_, r) => date(r.created_at) },
        ]}
      />
    </div>
  )
}
