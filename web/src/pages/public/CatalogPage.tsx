import { useEffect, useMemo, useState } from 'react'
import { Button, Drawer, Empty, InputNumber, Select, Skeleton, Slider, Space } from 'antd'
import { FilterOutlined } from '@ant-design/icons'
import { api, query } from '../../api/client'
import type { CatalogPage as CatalogResponse, ListingCard } from '../../api/types'
import ListingCardView from '../../components/ListingCardView'
import { SearchIcon } from '../../components/ui'
import { CATEGORY_LABELS, plural } from '../../utils/format'

const CHIPS: { value: string; label: string }[] = [
  { value: '', label: 'Все' },
  ...Object.entries(CATEGORY_LABELS).map(([value, label]) => ({ value, label })),
]

const SORTS = [
  { value: 'discount', label: 'По скидке' },
  { value: 'price_asc', label: 'Сначала дешевле' },
  { value: 'price_desc', label: 'Сначала дороже' },
  { value: 'expiry', label: 'Скоро сгорят' },
  { value: 'new', label: 'Новые' },
]

interface Filters {
  faceMin: number | null
  faceMax: number | null
  minDiscount: number
}

export default function CatalogPage() {
  const [q, setQ] = useState('')
  const [debounced, setDebounced] = useState('')
  const [category, setCategory] = useState('')
  const [sort, setSort] = useState('discount')
  const [filters, setFilters] = useState<Filters>({ faceMin: null, faceMax: null, minDiscount: 0 })
  const [draft, setDraft] = useState<Filters>(filters)
  const [open, setOpen] = useState(false)
  const [items, setItems] = useState<ListingCard[]>([])
  const [total, setTotal] = useState(0)
  const [cursor, setCursor] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [more, setMore] = useState(false)

  useEffect(() => {
    const t = setTimeout(() => setDebounced(q.trim()), 300)
    return () => clearTimeout(t)
  }, [q])

  const params = useMemo(
    () => ({
      q: debounced,
      category,
      sort,
      face_min: filters.faceMin ? filters.faceMin * 100 : null,
      face_max: filters.faceMax ? filters.faceMax * 100 : null,
      min_discount: filters.minDiscount || null,
      limit: 24,
    }),
    [debounced, category, sort, filters],
  )

  useEffect(() => {
    let alive = true
    setLoading(true)
    api<CatalogResponse>(`/listings${query(params)}`, { auth: false })
      .then((page) => {
        if (!alive) return
        setItems(page.items)
        setTotal(page.total)
        setCursor(page.next_cursor)
      })
      .catch(() => alive && setItems([]))
      .finally(() => alive && setLoading(false))
    return () => {
      alive = false
    }
  }, [params])

  const loadMore = async () => {
    if (!cursor) return
    setMore(true)
    try {
      const page = await api<CatalogResponse>(`/listings${query({ ...params, cursor })}`, { auth: false })
      setItems((prev) => [...prev, ...page.items])
      setCursor(page.next_cursor)
    } finally {
      setMore(false)
    }
  }

  const activeFilters = (filters.faceMin ? 1 : 0) + (filters.faceMax ? 1 : 0) + (filters.minDiscount ? 1 : 0)
  const sortLabel = SORTS.find((s) => s.value === sort)?.label

  return (
    <div>
      <section style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-end', gap: 24, flexWrap: 'wrap', marginBottom: 20 }}>
        <div>
          <h1 className="display">Каталог</h1>
          <p className="secondary" style={{ margin: '8px 0 0', maxWidth: 560 }}>
            Подарочные сертификаты со скидкой. Каждый проверен через магазин или модератором, а деньги продавец получает только после того, как код
            сработал.
          </p>
        </div>
        <Space>
          <Select value={sort} onChange={setSort} options={SORTS} style={{ width: 200 }} size="large" />
          <Button
            size="large"
            icon={<FilterOutlined />}
            onClick={() => {
              setDraft(filters)
              setOpen(true)
            }}
          >
            Фильтры{activeFilters ? ` · ${activeFilters}` : ''}
          </Button>
        </Space>
      </section>

      <label className="search">
        <SearchIcon />
        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Магазин, например, М.Видео" />
      </label>

      <div style={{ display: 'flex', gap: 8, overflowX: 'auto', padding: '16px 0 4px' }}>
        {CHIPS.map((chip) => (
          <button key={chip.value} className={`chip${category === chip.value ? ' active' : ''}`} onClick={() => setCategory(chip.value)}>
            {chip.label}
          </button>
        ))}
      </div>

      <div className="secondary" style={{ margin: '12px 0 16px' }}>
        {loading ? 'Загружаем…' : `${total} ${plural(total, 'проверенный сертификат', 'проверенных сертификата', 'проверенных сертификатов')} · ${sortLabel}`}
      </div>

      {loading ? (
        <div className="listing-grid">
          {Array.from({ length: 6 }).map((_, i) => (
            <div key={i} className="card">
              <Skeleton active avatar paragraph={{ rows: 2 }} />
            </div>
          ))}
        </div>
      ) : items.length === 0 ? (
        <div className="card" style={{ padding: 48 }}>
          <Empty description="Ничего не нашли. Попробуйте изменить запрос или фильтры" />
        </div>
      ) : (
        <>
          <div className="listing-grid">
            {items.map((item) => (
              <ListingCardView key={item.id} listing={item} />
            ))}
          </div>
          {cursor && (
            <div style={{ textAlign: 'center', marginTop: 24 }}>
              <Button size="large" loading={more} onClick={loadMore}>
                Показать ещё
              </Button>
            </div>
          )}
        </>
      )}

      <Drawer
        title="Фильтры"
        open={open}
        onClose={() => setOpen(false)}
        width={380}
        footer={
          <Space style={{ width: '100%', justifyContent: 'space-between' }}>
            <Button
              onClick={() => {
                const empty = { faceMin: null, faceMax: null, minDiscount: 0 }
                setDraft(empty)
                setFilters(empty)
                setOpen(false)
              }}
            >
              Сбросить
            </Button>
            <Button
              type="primary"
              onClick={() => {
                setFilters(draft)
                setOpen(false)
              }}
            >
              Показать
            </Button>
          </Space>
        }
      >
        <div className="caption" style={{ marginBottom: 8 }}>
          Номинал, ₽
        </div>
        <Space style={{ marginBottom: 24 }}>
          <InputNumber min={0} placeholder="от" value={draft.faceMin} onChange={(v) => setDraft({ ...draft, faceMin: v })} style={{ width: 150 }} />
          <InputNumber min={0} placeholder="до" value={draft.faceMax} onChange={(v) => setDraft({ ...draft, faceMax: v })} style={{ width: 150 }} />
        </Space>
        <div className="caption" style={{ marginBottom: 8 }}>
          Скидка не меньше {draft.minDiscount}%
        </div>
        <Slider min={0} max={50} step={5} value={draft.minDiscount} onChange={(v) => setDraft({ ...draft, minDiscount: v })} />
      </Drawer>
    </div>
  )
}
