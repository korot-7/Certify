import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Card, Col, Row, Statistic } from 'antd'
import dayjs from 'dayjs'
import { api } from '../../api/client'
import type { DisputeListItem, ModerationReview, Page, QueueItem, Report } from '../../api/types'
import { useAuth } from '../../auth/AuthContext'
import { rub } from '../../utils/format'

export default function PanelHome() {
  const { me } = useAuth()
  const [queue, setQueue] = useState<number | null>(null)
  const [disputes, setDisputes] = useState<number | null>(null)
  const [reviews, setReviews] = useState<number | null>(null)
  const [report, setReport] = useState<Report | null>(null)

  useEffect(() => {
    if (!me) return
    if (me.role === 'moderator') {
      api<Page<QueueItem>>('/admin/verification-queue?limit=100').then((p) => setQueue(p.items.length)).catch(() => setQueue(0))
      api<Page<DisputeListItem>>('/admin/disputes?limit=100')
        .then((p) => setDisputes(p.items.filter((d) => d.status !== 'resolved').length))
        .catch(() => setDisputes(0))
      api<ModerationReview[]>('/admin/reviews/moderation').then((r) => setReviews(r.length)).catch(() => setReviews(0))
    } else {
      const to = dayjs().format('YYYY-MM-DD')
      const from = dayjs().subtract(30, 'day').format('YYYY-MM-DD')
      api<Report>(`/admin/reports/summary?from=${from}&to=${to}`).then(setReport).catch(() => setReport(null))
    }
  }, [me])

  if (!me) return null

  return (
    <div>
      <h1 className="page-title">Здравствуйте, {me.display_name}</h1>
      {me.role === 'moderator' ? (
        <Row gutter={[16, 16]}>
          <Col xs={24} md={8}>
            <Link to="/panel/queue">
              <Card hoverable>
                <Statistic title="Ждут ручной проверки" value={queue ?? '…'} />
              </Card>
            </Link>
          </Col>
          <Col xs={24} md={8}>
            <Link to="/panel/disputes">
              <Card hoverable>
                <Statistic title="Открытые споры" value={disputes ?? '…'} valueStyle={{ color: disputes ? '#C2272D' : undefined }} />
              </Card>
            </Link>
          </Col>
          <Col xs={24} md={8}>
            <Link to="/panel/reviews">
              <Card hoverable>
                <Statistic title="Отзывы на модерации" value={reviews ?? '…'} />
              </Card>
            </Link>
          </Col>
        </Row>
      ) : (
        <>
          <div className="secondary" style={{ marginBottom: 12 }}>
            Последние 30 дней
          </div>
          <Row gutter={[16, 16]}>
            <Col xs={24} md={6}>
              <Card>
                <Statistic title="Завершённых сделок" value={report?.deals_completed ?? '…'} />
              </Card>
            </Col>
            <Col xs={24} md={6}>
              <Card>
                <Statistic title="Оборот" value={report ? rub(report.turnover) : '…'} />
              </Card>
            </Col>
            <Col xs={24} md={6}>
              <Card>
                <Statistic title="Комиссия сервиса" value={report ? rub(report.commission) : '…'} valueStyle={{ color: '#0B7A55' }} />
              </Card>
            </Col>
            <Col xs={24} md={6}>
              <Card>
                <Statistic title="Открыто споров" value={report?.disputes_opened ?? '…'} />
              </Card>
            </Col>
          </Row>
        </>
      )}
    </div>
  )
}
