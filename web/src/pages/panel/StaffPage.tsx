import { useCallback, useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { App, Button, Input, Space, Table } from 'antd'
import { api, query } from '../../api/client'
import type { AdminUser } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import StatusTag from '../../components/StatusTag'
import { ROLE_LABELS, USER_STATUS, date } from '../../utils/format'
import { errorText } from '../../utils/errors'

export default function StaffPage() {
  const { me } = useAuth()
  const navigate = useNavigate()
  const { message } = App.useApp()
  const [staff, setStaff] = useState<AdminUser[]>([])
  const [email, setEmail] = useState('')
  const [loading, setLoading] = useState(true)

  const load = useCallback(() => {
    setLoading(true)
    api<AdminUser[]>('/admin/staff')
      .then(setStaff)
      .finally(() => setLoading(false))
  }, [])

  useEffect(load, [load])

  const setRole = async (user: AdminUser, role: string) => {
    try {
      await api(`/admin/users/${user.id}/role`, { method: 'PATCH', body: { role } })
      message.success(`${user.display_name}: ${ROLE_LABELS[role]}`)
      load()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  const promote = async () => {
    const value = email.trim().toLowerCase()
    if (!value) return
    try {
      const found = await api<AdminUser[]>(`/admin/users${query({ q: value })}`)
      const user = found.find((u) => u.email.toLowerCase() === value)
      if (!user) {
        message.error('Пользователь с таким e-mail не найден — он должен сначала зарегистрироваться')
        return
      }
      await setRole(user, 'moderator')
      setEmail('')
    } catch (e) {
      message.error(errorText(e))
    }
  }

  return (
    <div>
      <h1 className="page-title">Сотрудники</h1>
      <Space.Compact style={{ marginBottom: 16, width: 520, maxWidth: '100%' }}>
        <Input placeholder="E-mail зарегистрированного пользователя" value={email} onChange={(e) => setEmail(e.target.value)} onPressEnter={promote} />
        <Button type="primary" onClick={promote}>
          Назначить модератором
        </Button>
      </Space.Compact>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={staff}
        pagination={false}
        columns={[
          { title: 'Имя', render: (_, r) => <a onClick={() => navigate(`/panel/users/${r.id}`)}>{r.display_name}</a> },
          { title: 'E-mail', dataIndex: 'email' },
          { title: 'Роль', render: (_, r) => ROLE_LABELS[r.role] },
          { title: 'Статус', render: (_, r) => <StatusTag map={USER_STATUS} value={r.status} /> },
          { title: 'С нами с', render: (_, r) => date(r.created_at) },
          {
            title: '',
            render: (_, r) =>
              r.id !== me?.id && (
                <Space>
                  {r.role === 'moderator' && <Button onClick={() => setRole(r, 'admin')}>Сделать администратором</Button>}
                  <Button danger onClick={() => setRole(r, 'user')}>
                    Снять роль
                  </Button>
                </Space>
              ),
          },
        ]}
      />
    </div>
  )
}
