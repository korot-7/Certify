import { useCallback, useEffect, useState } from 'react'
import { App, Button, Empty, Space, Table } from 'antd'
import { api } from '../../api/client'
import type { ModerationReview } from '../../api/types'
import { dateTime } from '../../utils/format'
import { errorText } from '../../utils/errors'

export default function ReviewsPage() {
  const { message } = App.useApp()
  const [items, setItems] = useState<ModerationReview[]>([])
  const [loading, setLoading] = useState(true)

  const load = useCallback(() => {
    setLoading(true)
    api<ModerationReview[]>('/admin/reviews/moderation')
      .then(setItems)
      .finally(() => setLoading(false))
  }, [])

  useEffect(load, [load])

  const act = async (id: string, action: 'publish' | 'remove') => {
    try {
      await api(`/admin/reviews/${id}/${action}`, { method: 'POST' })
      message.success(action === 'publish' ? 'Отзыв опубликован' : 'Отзыв удалён')
      load()
    } catch (e) {
      message.error(errorText(e))
    }
  }

  return (
    <div>
      <h1 className="page-title">Отзывы на модерации</h1>
      <p className="secondary" style={{ marginTop: -8 }}>
        Сюда попадают отзывы с контактами, ссылками или грубыми словами. До решения модератора они скрыты и не влияют на рейтинг.
      </p>
      <Table
        rowKey="id"
        loading={loading}
        dataSource={items}
        pagination={false}
        locale={{ emptyText: <Empty description="Нет отзывов на проверке" /> }}
        columns={[
          { title: 'Сделка', render: (_, r) => `№ ${r.deal_number}` },
          { title: 'Автор → кому', render: (_, r) => `${r.author} → ${r.target}` },
          { title: 'Оценка', render: (_, r) => '★'.repeat(r.score) },
          { title: 'Текст', render: (_, r) => <div style={{ maxWidth: 480, whiteSpace: 'pre-wrap' }}>{r.text}</div> },
          { title: 'Дата', render: (_, r) => dateTime(r.created_at) },
          {
            title: '',
            render: (_, r) => (
              <Space>
                <Button type="primary" onClick={() => act(r.id, 'publish')}>
                  Опубликовать
                </Button>
                <Button danger onClick={() => act(r.id, 'remove')}>
                  Удалить
                </Button>
              </Space>
            ),
          },
        ]}
      />
    </div>
  )
}
