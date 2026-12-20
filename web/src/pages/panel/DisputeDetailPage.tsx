import { useCallback, useEffect, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { App, Alert, Button, Card, Col, Descriptions, Input, InputNumber, Radio, Row, Skeleton, Space, Timeline } from 'antd'
import { api } from '../../api/client'
import type { DisputeDetail, PublicUser, StoreCheckResult } from '../../api/types'
import StatusTag from '../../components/StatusTag'
import { StoreLogo } from '../../components/ui'
import { ACTION_LABELS, DEAL_STATUS, DISPUTE_REASON, DISPUTE_STATUS, RESOLUTION, date, dateTime, rub } from '../../utils/format'
import { errorText } from '../../utils/errors'

const AUTHOR: Record<string, string> = { buyer: 'Покупатель', seller: 'Продавец', moderator: 'Модератор', system: 'Система' }

function Party({ title, user, disputes }: { title: string; user: PublicUser; disputes: number }) {
  return (
    <div className="stat-box">
      <div className="caption">{title}</div>
      <Link to={`/panel/users/${user.id}`} style={{ fontWeight: 600 }}>
        {user.display_name}
      </Link>
      <div className="secondary">
        {user.rating ? `★ ${user.rating.toFixed(1)} · ` : ''}
        {user.deals_count} сделок · споров: {disputes}
      </div>
    </div>
  )
}

function StoreCheck({ check }: { check: StoreCheckResult | null }) {
  if (!check) return <span className="muted">Запрос в магазин не выполнялся</span>
  const tone = check.hint === 'likely_buyer' ? 'error' : check.hint === 'likely_seller' ? 'success' : check.hint === 'partial' ? 'warning' : 'info'
  return (
    <Alert
      type={tone}
      showIcon
      message={check.hint_text ?? `Статус по API: ${check.status}`}
      description={
        <>
          Статус: {check.status} · остаток {rub(check.balance)} · последнее списание {dateTime(check.last_redeemed_at)}
          <br />
          Проверено {dateTime(check.checked_at)}
        </>
      }
    />
  )
}

export default function DisputeDetailPage() {
  const { id } = useParams()
  const { message, modal } = App.useApp()
  const [data, setData] = useState<DisputeDetail | null>(null)
  const [reply, setReply] = useState('')
  const [resolution, setResolution] = useState<'buyer' | 'seller' | 'partial'>('buyer')
  const [refund, setRefund] = useState<number | null>(null)
  const [text, setText] = useState('')
  const [busy, setBusy] = useState(false)

  const load = useCallback(() => api<DisputeDetail>(`/admin/disputes/${id}`).then(setData), [id])

  useEffect(() => {
    load().catch((e) => message.error(errorText(e)))
  }, [load, message])

  if (!data) return <Skeleton active paragraph={{ rows: 12 }} />
  const { dispute, deal, listing } = data
  const resolved = dispute.status === 'resolved'

  const send = async () => {
    if (!reply.trim()) return
    setBusy(true)
    try {
      await api(`/disputes/${dispute.id}/messages`, { method: 'POST', body: { text: reply.trim(), attachment_keys: [] } })
      setReply('')
      await load()
    } catch (e) {
      message.error(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  const recheck = async () => {
    setBusy(true)
    try {
      await api(`/admin/disputes/${dispute.id}/recheck`, { method: 'POST' })
      await load()
      message.success('Ответ магазина обновлён')
    } catch (e) {
      message.error(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  const resolve = () => {
    if (!text.trim()) {
      message.warning('Опишите обоснование решения — его увидят обе стороны')
      return
    }
    if (resolution === 'partial' && (!refund || refund <= 0)) {
      message.warning('Укажите сумму возврата')
      return
    }
    modal.confirm({
      title: 'Вынести решение?',
      content: `${RESOLUTION[resolution]}${resolution === 'partial' ? `: вернуть ${rub((refund ?? 0) * 100)}` : ''}. Решение необратимо: деньги будут возвращены или переведены продавцу.`,
      okText: 'Вынести решение',
      cancelText: 'Отмена',
      onOk: async () => {
        try {
          await api(`/admin/disputes/${dispute.id}/resolve`, {
            method: 'POST',
            body: { resolution, refund_amount: resolution === 'partial' ? Math.round((refund ?? 0) * 100) : undefined, text: text.trim() },
          })
          message.success('Решение вынесено, стороны уведомлены')
          await load()
        } catch (e) {
          message.error(errorText(e))
        }
      },
    })
  }

  return (
    <div>
      <Link to="/panel/disputes">← Все споры</Link>
      <Space style={{ margin: '12px 0 16px', display: 'flex' }} align="center">
        <h1 className="page-title" style={{ margin: 0 }}>
          Спор по сделке № {deal.number}
        </h1>
        <StatusTag map={DISPUTE_STATUS} value={dispute.status} />
      </Space>
      <Row gutter={[16, 16]}>
        <Col xs={24} xl={15}>
          <Space direction="vertical" size={16} style={{ width: '100%' }}>
            <Card title="Сделка">
              <Space align="start" size={16} style={{ marginBottom: 16 }}>
                <StoreLogo store={listing.store} size={48} />
                <div>
                  <div className="subtitle">{listing.store.name}</div>
                  <div className="secondary">
                    Номинал {rub(listing.face_value)} · остаток {rub(listing.balance)} · до {date(listing.expires_on)}
                  </div>
                </div>
              </Space>
              <Descriptions column={2} size="small">
                <Descriptions.Item label="Сумма">{rub(deal.amount)}</Descriptions.Item>
                <Descriptions.Item label="Комиссия">{rub(deal.commission)}</Descriptions.Item>
                <Descriptions.Item label="Статус">
                  <StatusTag map={DEAL_STATUS} value={deal.status} />
                </Descriptions.Item>
                <Descriptions.Item label="Код выдан">{dateTime(deal.code_revealed_at)}</Descriptions.Item>
                <Descriptions.Item label="Причина">{DISPUTE_REASON[dispute.reason]}</Descriptions.Item>
                <Descriptions.Item label="Ответ продавца до">{dateTime(dispute.seller_deadline)}</Descriptions.Item>
              </Descriptions>
              <Row gutter={8} style={{ marginTop: 12 }}>
                <Col span={12}>
                  <Party title="Покупатель" user={data.buyer} disputes={data.buyer_disputes} />
                </Col>
                <Col span={12}>
                  <Party title="Продавец" user={data.seller} disputes={data.seller_disputes} />
                </Col>
              </Row>
            </Card>

            <Card
              title="Ответ API магазина"
              extra={
                !resolved && (
                  <Button onClick={recheck} loading={busy}>
                    Запросить повторно
                  </Button>
                )
              }
            >
              <StoreCheck check={dispute.store_check_result} />
            </Card>

            <Card title="Переписка">
              <div className="chat">
                {dispute.messages.map((m) => (
                  <div key={m.id} className={`bubble ${m.author_role}`}>
                    <div className="caption" style={{ marginBottom: 4 }}>
                      {AUTHOR[m.author_role]} · {m.author_name} · {dateTime(m.created_at)}
                    </div>
                    <div style={{ whiteSpace: 'pre-wrap' }}>{m.text}</div>
                    {m.attachments.length > 0 && (
                      <Space wrap style={{ marginTop: 8 }}>
                        {m.attachments.map((url, i) => (
                          <a key={url} href={url} target="_blank" rel="noreferrer">
                            Вложение {i + 1}
                          </a>
                        ))}
                      </Space>
                    )}
                  </div>
                ))}
              </div>
              {!resolved && (
                <Space.Compact style={{ width: '100%', marginTop: 16 }}>
                  <Input placeholder="Вопрос сторонам" value={reply} onChange={(e) => setReply(e.target.value)} onPressEnter={send} />
                  <Button type="primary" onClick={send} loading={busy}>
                    Отправить
                  </Button>
                </Space.Compact>
              )}
            </Card>
          </Space>
        </Col>
        <Col xs={24} xl={9}>
          <Space direction="vertical" size={16} style={{ width: '100%' }}>
            <Card title="Решение">
              {resolved ? (
                <Alert
                  type="success"
                  showIcon
                  message={RESOLUTION[dispute.resolution ?? '']}
                  description={
                    <>
                      {dispute.refund_amount ? <div>Возврат: {rub(dispute.refund_amount)}</div> : null}
                      <div>{dispute.resolution_text}</div>
                      <div className="muted">{dateTime(dispute.resolved_at)}</div>
                    </>
                  }
                />
              ) : (
                <Space direction="vertical" style={{ width: '100%' }}>
                  <Radio.Group value={resolution} onChange={(e) => setResolution(e.target.value)}>
                    <Space direction="vertical">
                      <Radio value="buyer">В пользу покупателя — полный возврат {rub(deal.amount)}</Radio>
                      <Radio value="seller">В пользу продавца — выплата продавцу</Radio>
                      <Radio value="partial">Частичный возврат</Radio>
                    </Space>
                  </Radio.Group>
                  {resolution === 'partial' && (
                    <InputNumber
                      addonAfter="₽"
                      min={1}
                      max={deal.amount / 100}
                      value={refund}
                      onChange={setRefund}
                      placeholder="Сумма возврата"
                      style={{ width: '100%' }}
                    />
                  )}
                  <Input.TextArea rows={4} placeholder="Обоснование решения" value={text} onChange={(e) => setText(e.target.value)} />
                  <Button type="primary" block size="large" onClick={resolve}>
                    Вынести решение
                  </Button>
                </Space>
              )}
            </Card>
            <Card title="Журнал событий">
              <Timeline
                items={data.audit.map((a) => ({
                  children: (
                    <>
                      <div style={{ fontWeight: 500 }}>{ACTION_LABELS[a.action] ?? a.action}</div>
                      <div className="muted" style={{ fontSize: 12 }}>
                        {dateTime(a.at)} · {a.actor_name}
                      </div>
                    </>
                  ),
                }))}
              />
            </Card>
          </Space>
        </Col>
      </Row>
    </div>
  )
}
