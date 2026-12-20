import { useEffect, useState } from 'react'
import { App, Button, Card, Col, Form, InputNumber, Row, Select, Skeleton } from 'antd'
import { api } from '../../api/client'
import type { Settings } from '../../api/types'
import { errorText } from '../../utils/errors'

interface FormValues {
  commission_rate: number
  referral_commission_rate: number
  reservation_minutes: number
  confirm_window_hours: number
  seller_dispute_answer_hours: number
  face_value_min: number
  face_value_max: number
  price_min_share: number
  min_days_to_expiry: number
  daily_purchase_limit: number
  expiry_reminder_days: number[]
}

function toForm(s: Settings): FormValues {
  return {
    ...s,
    commission_rate: Number(s.commission_rate) * 100,
    referral_commission_rate: Number(s.referral_commission_rate) * 100,
    price_min_share: Number(s.price_min_share) * 100,
    face_value_min: s.face_value_min / 100,
    face_value_max: s.face_value_max / 100,
  }
}

export default function SettingsPage() {
  const { message } = App.useApp()
  const [form] = Form.useForm<FormValues>()
  const [loaded, setLoaded] = useState(false)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    api<Settings>('/admin/settings').then((s) => {
      form.setFieldsValue(toForm(s))
      setLoaded(true)
    })
  }, [form])

  const save = async (v: FormValues) => {
    setSaving(true)
    try {
      const s = await api<Settings>('/admin/settings', {
        method: 'PATCH',
        body: {
          ...v,
          commission_rate: +(v.commission_rate / 100).toFixed(4),
          referral_commission_rate: +(v.referral_commission_rate / 100).toFixed(4),
          price_min_share: +(v.price_min_share / 100).toFixed(4),
          face_value_min: Math.round(v.face_value_min * 100),
          face_value_max: Math.round(v.face_value_max * 100),
          expiry_reminder_days: v.expiry_reminder_days.map(Number),
        },
      })
      form.setFieldsValue(toForm(s))
      message.success('Правила обновлены. Изменение записано в журнал аудита')
    } catch (e) {
      message.error(errorText(e))
    } finally {
      setSaving(false)
    }
  }

  return (
    <div style={{ maxWidth: 960 }}>
      <h1 className="page-title">Правила сервиса</h1>
      {!loaded && <Skeleton active />}
      <Form form={form} layout="vertical" onFinish={save} style={{ display: loaded ? 'block' : 'none' }}>
        <Row gutter={16}>
          <Col xs={24} md={12}>
            <Card title="Комиссии" style={{ marginBottom: 16 }}>
              <Form.Item name="commission_rate" label="Комиссия с продавца" rules={[{ required: true }]}>
                <InputNumber min={0} max={50} step={0.5} addonAfter="%" style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="referral_commission_rate" label="Комиссия для пригласивших друзей" rules={[{ required: true }]}>
                <InputNumber min={0} max={50} step={0.5} addonAfter="%" style={{ width: '100%' }} />
              </Form.Item>
            </Card>
          </Col>
          <Col xs={24} md={12}>
            <Card title="Таймеры сделки" style={{ marginBottom: 16 }}>
              <Form.Item name="reservation_minutes" label="Бронь на оплату" rules={[{ required: true }]}>
                <InputNumber min={1} addonAfter="мин" style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="confirm_window_hours" label="Окно проверки кода покупателем" rules={[{ required: true }]}>
                <InputNumber min={1} addonAfter="ч" style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="seller_dispute_answer_hours" label="Срок ответа продавца в споре" rules={[{ required: true }]}>
                <InputNumber min={1} addonAfter="ч" style={{ width: '100%' }} />
              </Form.Item>
            </Card>
          </Col>
          <Col xs={24} md={12}>
            <Card title="Ограничения на объявления" style={{ marginBottom: 16 }}>
              <Row gutter={8}>
                <Col span={12}>
                  <Form.Item name="face_value_min" label="Номинал от" rules={[{ required: true }]}>
                    <InputNumber min={1} addonAfter="₽" style={{ width: '100%' }} />
                  </Form.Item>
                </Col>
                <Col span={12}>
                  <Form.Item name="face_value_max" label="Номинал до" rules={[{ required: true }]}>
                    <InputNumber min={1} addonAfter="₽" style={{ width: '100%' }} />
                  </Form.Item>
                </Col>
              </Row>
              <Form.Item name="price_min_share" label="Минимальная цена от остатка" rules={[{ required: true }]}>
                <InputNumber min={10} max={100} addonAfter="%" style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="min_days_to_expiry" label="Минимум дней до окончания срока" rules={[{ required: true }]}>
                <InputNumber min={1} style={{ width: '100%' }} />
              </Form.Item>
            </Card>
          </Col>
          <Col xs={24} md={12}>
            <Card title="Антифрод и напоминания" style={{ marginBottom: 16 }}>
              <Form.Item name="daily_purchase_limit" label="Покупок на аккаунт в сутки" rules={[{ required: true }]}>
                <InputNumber min={1} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name="expiry_reminder_days" label="Напоминать продавцу за N дней до сгорания">
                <Select mode="tags" tokenSeparators={[',', ' ']} />
              </Form.Item>
            </Card>
          </Col>
        </Row>
        <Button type="primary" size="large" htmlType="submit" loading={saving}>
          Сохранить правила
        </Button>
      </Form>
    </div>
  )
}
