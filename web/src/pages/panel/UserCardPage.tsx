import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { App, Alert, Button, Card, Checkbox, Descriptions, Form, Input, InputNumber, Modal, Radio, Select, Skeleton, Space, Table, Tabs } from 'antd'
import { api } from '../../api/client'
import type { AdminUserCard } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import StatusTag from '../../components/StatusTag'
import { Avatar } from '../../components/ui'
import { ACTION_LABELS, DEAL_STATUS, DISPUTE_STATUS, RESOLUTION, ROLE_LABELS, USER_STATUS, date, dateTime, rub } from '../../utils/format'
import { errorText } from '../../utils/errors'

export default function UserCardPage() {
  const { id } = useParams()
  const { me } = useAuth()
  const { message } = App.useApp()
  const [user, setUser] = useState<AdminUserCard | null>(null)
  const [blockOpen, setBlockOpen] = useState(false)
  const [form] = Form.useForm()

  const load = useCallback(() => api<AdminUserCard>(`/admin/users/${id}`).then(setUser), [id])

  useEffect(() => {
    load().catch((e) => message.error(errorText(e)))
  }, [load, message])

  if (!user || !me) return <Skeleton active paragraph={{ rows: 10 }} />

  const isModerator = me.role === 'moderator'
  const isAdmin = me.role === 'admin'
  const isStaff = user.role !== 'user'

  const block = async (values: { kind: string; reason: string; duration?: number; permanent?: boolean }) => {
    try {
      await api(`/admin/users/${user.id}/block`, {
        method: 'POST',
        body: { kind: values.kind, reason: values.reason, duration_days: values.kind === 'block' && !values.permanent ? values.duration : undefined },
      })
      message.success(values.kind === 'warning' ? 'Предупреждение отправлено' : 'Пользователь заблокирован, активные сессии завершены')
      setBlockOpen(false)
      form.resetFields()
      load()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  const unblock = async () => {
    try {
      await api(`/admin/users/${user.id}/unblock`, { method: 'POST' })
      message.success('Блокировка снята')
      load()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  const changeRole = async (role: string) => {
    try {
      await api(`/admin/users/${user.id}/role`, { method: 'PATCH', body: { role } })
      message.success('Роль изменена')
      load()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  return (
    <div>
      <Link to="/panel/users">← Пользователи</Link>
      <Card style={{ marginTop: 12 }}>
        <Space align="start" size={16} style={{ width: '100%', justifyContent: 'space-between', flexWrap: 'wrap' }}>
          <Space size={16}>
            <Avatar name={user.display_name} size={56} />
            <div>
              <h1 className="page-title" style={{ margin: 0 }}>
                {user.display_name}
              </h1>
              <div className="secondary">
                {user.email} · {user.phone ?? 'телефон не указан'} {user.phone_verified ? '(подтверждён)' : ''}
              </div>
              <Space style={{ marginTop: 8 }}>
                <StatusTag map={USER_STATUS} value={user.status} />
                <span className="badge tone-neutral">{ROLE_LABELS[user.role]}</span>
              </Space>
            </div>
          </Space>
          <Space wrap>
            {isModerator && !isStaff && user.status !== 'blocked' && (
              <Button danger onClick={() => setBlockOpen(true)}>
                Предупредить или заблокировать
              </Button>
            )}
            {isModerator && user.status === 'blocked' && <Button onClick={unblock}>Снять блокировку</Button>}
            {isAdmin && user.id !== me.id && (
              <Select
                value={user.role}
                style={{ width: 200 }}
                onChange={changeRole}
                options={Object.entries(ROLE_LABELS).map(([value, label]) => ({ value, label }))}
              />
            )}
          </Space>
        </Space>
        {user.status === 'blocked' && (
          <Alert
            style={{ marginTop: 16 }}
            type="error"
            showIcon
            message={`Заблокирован ${user.blocked_until ? `до ${dateTime(user.blocked_until)}` : 'бессрочно'}`}
            description={user.block_reason}
          />
        )}
        {user.listings_hidden && (
          <Alert style={{ marginTop: 16 }} type="warning" showIcon message="Объявления скрыты из каталога: 3 и более проигранных спора" />
        )}
        <Descriptions style={{ marginTop: 16 }} column={{ xs: 1, md: 3 }} size="small">
          <Descriptions.Item label="Рейтинг">{user.rating ? `★ ${user.rating.toFixed(1)} · ${user.reviews_count} отзывов` : '—'}</Descriptions.Item>
          <Descriptions.Item label="Сделок">{user.deals_count}</Descriptions.Item>
          <Descriptions.Item label="Активных объявлений">{user.active_listings}</Descriptions.Item>
          <Descriptions.Item label="Проиграно споров">{user.disputes_lost}</Descriptions.Item>
          <Descriptions.Item label="Регистрация">{date(user.created_at)}</Descriptions.Item>
          <Descriptions.Item label="Устройства">{user.devices.map((d) => d.platform).join(', ') || '—'}</Descriptions.Item>
        </Descriptions>
      </Card>

      <Card style={{ marginTop: 16 }}>
        <Tabs
          items={[
            {
              key: 'deals',
              label: `Сделки · ${user.deals.length}`,
              children: (
                <Table
                  rowKey="id"
                  size="small"
                  dataSource={user.deals}
                  pagination={{ pageSize: 10 }}
                  columns={[
                    { title: '№', dataIndex: 'number' },
                    { title: 'Магазин', dataIndex: 'store' },
                    { title: 'Роль', render: (_, r) => (r.role === 'buyer' ? 'Покупатель' : 'Продавец') },
                    { title: 'Сумма', render: (_, r) => rub(r.amount) },
                    { title: 'Статус', render: (_, r) => <StatusTag map={DEAL_STATUS} value={r.status} /> },
                    { title: 'Дата', render: (_, r) => dateTime(r.created_at) },
                  ]}
                />
              ),
            },
            {
              key: 'disputes',
              label: `Споры · ${user.disputes.length}`,
              children: (
                <Table
                  rowKey="id"
                  size="small"
                  dataSource={user.disputes}
                  pagination={false}
                  columns={[
                    {
                      title: 'Сделка',
                      render: (_, r) => (isModerator ? <Link to={`/panel/disputes/${r.id}`}>№ {r.deal_number}</Link> : `№ ${r.deal_number}`),
                    },
                    { title: 'Роль', render: (_, r) => (r.role === 'buyer' ? 'Покупатель' : 'Продавец') },
                    { title: 'Статус', render: (_, r) => <StatusTag map={DISPUTE_STATUS} value={r.status} /> },
                    { title: 'Решение', render: (_, r) => RESOLUTION[r.resolution] ?? '—' },
                    { title: 'Дата', render: (_, r) => dateTime(r.created_at) },
                  ]}
                />
              ),
            },
            {
              key: 'reviews',
              label: `Отзывы · ${user.reviews.length}`,
              children: (
                <Table
                  rowKey={(r) => r.created_at + r.author}
                  size="small"
                  dataSource={user.reviews}
                  pagination={{ pageSize: 10 }}
                  columns={[
                    { title: 'Оценка', render: (_, r) => '★'.repeat(r.score) },
                    { title: 'Текст', render: (_, r) => r.text || <span className="muted">—</span> },
                    { title: 'Автор', dataIndex: 'author' },
                    { title: 'Скрыт', render: (_, r) => (r.hidden ? 'Да' : '') },
                    { title: 'Дата', render: (_, r) => date(r.created_at) },
                  ]}
                />
              ),
            },
            {
              key: 'complaints',
              label: `Жалобы и санкции · ${user.complaints.length}`,
              children: (
                <Table
                  rowKey={(r) => r.at + r.action}
                  size="small"
                  dataSource={user.complaints}
                  pagination={false}
                  columns={[
                    { title: 'Событие', render: (_, r) => ACTION_LABELS[r.action] ?? r.action },
                    { title: 'Кто', dataIndex: 'actor' },
                    { title: 'Детали', render: (_, r) => <code style={{ fontSize: 12 }}>{JSON.stringify(r.details)}</code> },
                    { title: 'Когда', render: (_, r) => dateTime(r.at) },
                  ]}
                />
              ),
            },
            {
              key: 'sessions',
              label: `Сессии · ${user.sessions.length}`,
              children: (
                <Table
                  rowKey="id"
                  size="small"
                  dataSource={user.sessions}
                  pagination={false}
                  columns={[
                    { title: 'Устройство', render: (_, r) => r.device_name ?? '—' },
                    { title: 'IP', render: (_, r) => r.ip ?? '—' },
                    { title: 'Начата', render: (_, r) => dateTime(r.created_at) },
                  ]}
                />
              ),
            },
          ]}
        />
      </Card>

      <Modal title="Санкции" open={blockOpen} onCancel={() => setBlockOpen(false)} onOk={() => form.submit()} okText="Применить" cancelText="Отмена" okButtonProps={{ danger: true }}>
        <Form form={form} layout="vertical" onFinish={block} initialValues={{ kind: 'warning', duration: 7 }}>
          <Form.Item name="kind">
            <Radio.Group>
              <Radio.Button value="warning">Предупреждение</Radio.Button>
              <Radio.Button value="block">Блокировка</Radio.Button>
            </Radio.Group>
          </Form.Item>
          <Form.Item noStyle shouldUpdate={(a, b) => a.kind !== b.kind || a.permanent !== b.permanent}>
            {({ getFieldValue }) =>
              getFieldValue('kind') === 'block' && (
                <Space align="baseline">
                  <Form.Item name="duration" label="Срок, дней">
                    <InputNumber min={1} max={365} disabled={getFieldValue('permanent')} />
                  </Form.Item>
                  <Form.Item name="permanent" valuePropName="checked">
                    <Checkbox>Бессрочно</Checkbox>
                  </Form.Item>
                </Space>
              )
            }
          </Form.Item>
          <Form.Item name="reason" label="Причина" rules={[{ required: true, message: 'Укажите причину — её увидит пользователь' }]}>
            <Input.TextArea rows={3} />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  )
}
