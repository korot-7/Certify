import { useEffect, useState } from 'react'
import { Card, Col, DatePicker, Row, Skeleton, Statistic, Table } from 'antd'
import dayjs, { type Dayjs } from 'dayjs'
import { api } from '../../api/client'
import type { Report } from '../../api/types'
import { rub } from '../../utils/format'

function Bars({ data }: { data: Report['by_day'] }) {
  if (data.length === 0) return <div className="muted">Нет завершённых сделок за период</div>
  const max = Math.max(...data.map((d) => d.turnover), 1)
  return (
    <div style={{ display: 'flex', alignItems: 'flex-end', gap: 6, height: 180, paddingTop: 8 }}>
      {data.map((d) => (
        <div key={d.day} title={`${dayjs(d.day).format('DD.MM')}: ${rub(d.turnover)}, ${d.deals} сделок`} style={{ flex: 1, textAlign: 'center' }}>
          <div style={{ height: Math.max(4, (d.turnover / max) * 150), background: 'var(--primary)', borderRadius: '6px 6px 0 0' }} />
          <div className="muted" style={{ fontSize: 11, marginTop: 4 }}>
            {dayjs(d.day).format('DD.MM')}
          </div>
        </div>
      ))}
    </div>
  )
}

export default function ReportsPage() {
  const [range, setRange] = useState<[Dayjs, Dayjs]>([dayjs().subtract(30, 'day'), dayjs()])
  const [report, setReport] = useState<Report | null>(null)

  useEffect(() => {
    setReport(null)
    api<Report>(`/admin/reports/summary?from=${range[0].format('YYYY-MM-DD')}&to=${range[1].format('YYYY-MM-DD')}`).then(setReport)
  }, [range])

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 16, flexWrap: 'wrap', gap: 12 }}>
        <h1 className="page-title" style={{ margin: 0 }}>
          Отчёты
        </h1>
        <DatePicker.RangePicker value={range} format="DD.MM.YYYY" allowClear={false} onChange={(v) => v && v[0] && v[1] && setRange([v[0], v[1]])} />
      </div>
      {!report ? (
        <Skeleton active />
      ) : (
        <>
          <Row gutter={[16, 16]}>
            {[
              ['Оборот', rub(report.turnover)],
              ['Комиссия сервиса', rub(report.commission)],
              ['Завершено сделок', report.deals_completed],
              ['Возвращено покупателям', rub(report.refunded)],
            ].map(([title, value]) => (
              <Col xs={12} lg={6} key={String(title)}>
                <Card>
                  <Statistic title={title} value={value} />
                </Card>
              </Col>
            ))}
          </Row>
          <Card title="Оборот по дням" style={{ marginTop: 16 }}>
            <Bars data={report.by_day} />
          </Card>
          <Row gutter={[16, 16]} style={{ marginTop: 16 }}>
            <Col xs={24} md={12}>
              <Card title="Сделки и споры">
                <Table
                  size="small"
                  pagination={false}
                  showHeader={false}
                  rowKey="k"
                  dataSource={[
                    { k: 'Создано сделок', v: report.deals_created },
                    { k: 'Отменено броней', v: report.deals_cancelled },
                    { k: 'Открыто споров', v: report.disputes_opened },
                    { k: 'Решено в пользу покупателя', v: report.disputes_for_buyer },
                    { k: 'Решено в пользу продавца', v: report.disputes_for_seller },
                  ]}
                  columns={[{ dataIndex: 'k' }, { dataIndex: 'v', align: 'right' }]}
                />
              </Card>
            </Col>
            <Col xs={24} md={12}>
              <Card title="Объявления и пользователи">
                <Table
                  size="small"
                  pagination={false}
                  showHeader={false}
                  rowKey="k"
                  dataSource={[
                    { k: 'Новых объявлений', v: report.listings_created },
                    { k: 'Отклонено при проверке', v: report.listings_rejected },
                    { k: 'Новых пользователей', v: report.users_registered },
                  ]}
                  columns={[{ dataIndex: 'k' }, { dataIndex: 'v', align: 'right' }]}
                />
              </Card>
            </Col>
          </Row>
        </>
      )}
    </div>
  )
}
