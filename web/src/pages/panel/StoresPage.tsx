import { useCallback, useEffect, useState } from 'react'
import { App, Button, ColorPicker, Drawer, Form, Input, Select, Space, Switch, Table, Tag } from 'antd'
import { PlusOutlined } from '@ant-design/icons'
import { api } from '../../api/client'
import type { StoreAdmin } from '../../api/types'
import { StoreLogo } from '../../components/ui'
import { CATEGORY_LABELS } from '../../utils/format'
import { errorText } from '../../utils/errors'

interface StoreForm {
  name: string
  category: string
  brand_color?: string
  logo_url?: string
  code_pattern?: string
  has_pin: boolean
  integration?: string | null
  api_key?: string
  balance_check_url?: string
  is_active: boolean
}

export default function StoresPage() {
  const { message, modal } = App.useApp()
  const [items, setItems] = useState<StoreAdmin[]>([])
  const [adapters, setAdapters] = useState<string[]>([])
  const [loading, setLoading] = useState(true)
  const [editing, setEditing] = useState<StoreAdmin | 'new' | null>(null)
  const [saving, setSaving] = useState(false)
  const [form] = Form.useForm<StoreForm>()

  const load = useCallback(() => {
    setLoading(true)
    api<StoreAdmin[]>('/admin/stores')
      .then(setItems)
      .finally(() => setLoading(false))
  }, [])

  useEffect(() => {
    load()
    api<string[]>('/admin/stores/adapters').then(setAdapters)
  }, [load])

  const openEditor = (store: StoreAdmin | 'new') => {
    setEditing(store)
    form.resetFields()
    if (store === 'new') {
      form.setFieldsValue({ has_pin: false, is_active: true, category: 'electronics', brand_color: '#3B3BD8' })
    } else {
      form.setFieldsValue({
        name: store.name,
        category: store.category,
        brand_color: store.brand_color ?? undefined,
        logo_url: store.logo_url ?? undefined,
        code_pattern: store.code_pattern ?? undefined,
        has_pin: store.has_pin,
        integration: store.integration,
        balance_check_url: store.balance_check_url ?? undefined,
        is_active: store.is_active,
      })
    }
  }

  const save = async (values: StoreForm) => {
    setSaving(true)
    const color = typeof values.brand_color === 'string' ? values.brand_color : undefined
    const body = {
      name: values.name,
      category: values.category,
      brand_color: color ?? '',
      logo_url: values.logo_url ?? '',
      code_pattern: values.code_pattern ?? '',
      has_pin: values.has_pin,
      integration: values.integration ?? '',
      integration_credentials: values.api_key ? { api_key: values.api_key } : undefined,
      balance_check_url: values.balance_check_url ?? '',
      is_active: values.is_active,
    }
    try {
      if (editing === 'new') {
        const result = await api<{ store: StoreAdmin; integration_test: { ok: boolean; error?: string; latency_ms: number } | null }>('/admin/stores', {
          method: 'POST',
          body,
        })
        if (result.integration_test && !result.integration_test.ok) {
          modal.warning({
            title: 'Магазин добавлен без интеграции',
            content: `Тестовый запрос не прошёл: ${result.integration_test.error}. Сертификаты будут уходить на ручную проверку.`,
          })
        } else {
          message.success(result.integration_test ? `Магазин добавлен, интеграция отвечает (${result.integration_test.latency_ms} мс)` : 'Магазин добавлен')
        }
      } else if (editing) {
        await api(`/admin/stores/${editing.id}`, { method: 'PATCH', body })
        message.success('Изменения сохранены')
      }
      setEditing(null)
      load()
    } catch (e) {
      message.error(errorText(e))
    } finally {
      setSaving(false)
    }
  }

  const test = async (store: StoreAdmin) => {
    try {
      const r = await api<{ ok: boolean; latency_ms: number; error: string | null }>(`/admin/stores/${store.id}/test-integration`, { method: 'POST' })
      if (r.ok) message.success(`${store.name}: интеграция отвечает, ${r.latency_ms} мс`)
      else message.error(`${store.name}: ${r.error}`)
    } catch (e) {
      message.error(errorText(e))
    }
  }

  return (
    <div>
      <Space style={{ width: '100%', justifyContent: 'space-between', marginBottom: 16 }}>
        <h1 className="page-title" style={{ margin: 0 }}>
          Магазины
        </h1>
        <Button type="primary" icon={<PlusOutlined />} onClick={() => openEditor('new')}>
          Добавить магазин
        </Button>
      </Space>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={items}
        pagination={false}
        columns={[
          {
            title: 'Магазин',
            render: (_, r) => (
              <Space>
                <StoreLogo store={r} size={36} />
                <div>
                  <div style={{ fontWeight: 600 }}>{r.name}</div>
                  <div className="muted" style={{ fontSize: 12 }}>
                    {r.slug}
                  </div>
                </div>
              </Space>
            ),
          },
          { title: 'Категория', render: (_, r) => CATEGORY_LABELS[r.category] },
          { title: 'Формат кода', render: (_, r) => (r.code_pattern ? <code>{r.code_pattern}</code> : <span className="muted">любой</span>) },
          { title: 'PIN', render: (_, r) => (r.has_pin ? 'Да' : '—') },
          {
            title: 'Проверка',
            render: (_, r) => (r.integration ? <Tag color="green">API · {r.integration}</Tag> : <Tag>Модератор</Tag>),
          },
          { title: 'Активен', render: (_, r) => (r.is_active ? 'Да' : <Tag color="red">Скрыт</Tag>) },
          {
            title: '',
            render: (_, r) => (
              <Space>
                {r.integration && <Button onClick={() => test(r)}>Тест API</Button>}
                <Button onClick={() => openEditor(r)}>Изменить</Button>
              </Space>
            ),
          },
        ]}
      />
      <Drawer
        title={editing === 'new' ? 'Новый магазин' : 'Настройки магазина'}
        open={!!editing}
        onClose={() => setEditing(null)}
        width={480}
        extra={
          <Button type="primary" loading={saving} onClick={() => form.submit()}>
            Сохранить
          </Button>
        }
      >
        <Form form={form} layout="vertical" onFinish={save}>
          <Form.Item name="name" label="Название" rules={[{ required: true, message: 'Укажите название' }]}>
            <Input />
          </Form.Item>
          <Form.Item name="category" label="Категория" rules={[{ required: true }]}>
            <Select options={Object.entries(CATEGORY_LABELS).map(([value, label]) => ({ value, label }))} />
          </Form.Item>
          <Form.Item name="brand_color" label="Цвет плитки" getValueFromEvent={(c) => c.toHexString().toUpperCase()}>
            <ColorPicker format="hex" showText disabledAlpha />
          </Form.Item>
          <Form.Item name="logo_url" label="Ссылка на логотип">
            <Input placeholder="https://…" />
          </Form.Item>
          <Form.Item name="code_pattern" label="Формат кода (регулярное выражение)" extra="Например, ^MV-\d{4}-\d{4}-\d{4}$">
            <Input />
          </Form.Item>
          <Form.Item name="has_pin" label="Нужен PIN" valuePropName="checked">
            <Switch />
          </Form.Item>
          <Form.Item name="integration" label="Интеграция для автопроверки">
            <Select allowClear placeholder="Нет — ручная проверка" options={adapters.map((a) => ({ value: a, label: a }))} />
          </Form.Item>
          <Form.Item name="api_key" label="Ключ API магазина" extra="Хранится в зашифрованном виде и больше не показывается">
            <Input.Password autoComplete="new-password" placeholder={editing !== 'new' && editing?.has_credentials ? 'Задан — оставьте пустым' : ''} />
          </Form.Item>
          <Form.Item name="balance_check_url" label="Страница проверки баланса">
            <Input placeholder="https://…" />
          </Form.Item>
          <Form.Item name="is_active" label="Показывать в приложении" valuePropName="checked">
            <Switch />
          </Form.Item>
        </Form>
      </Drawer>
    </div>
  )
}
