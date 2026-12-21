import dayjs from 'dayjs'
import 'dayjs/locale/ru'

dayjs.locale('ru')

export function rub(kopecks: number | null | undefined) {
  if (kopecks === null || kopecks === undefined) return '—'
  const value = Math.round(kopecks) / 100
  const formatted = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 2 }).format(value).replace(/\u00a0/g, ' ')
  return `${formatted} ₽`
}

export function date(value: string | null | undefined) {
  return value ? dayjs(value).format('DD.MM.YYYY') : '—'
}

export function dateTime(value: string | null | undefined) {
  return value ? dayjs(value).format('DD.MM.YYYY HH:mm') : '—'
}

export function initials(name: string) {
  const words = name.replace(/[^\p{L}\p{N}\s.]/gu, ' ').split(/[\s.]+/).filter(Boolean)
  if (words.length >= 2) return (words[0][0] + words[1][0]).toUpperCase()
  const word = words[0] ?? '?'
  return word.slice(0, 2).toUpperCase()
}

export function plural(n: number, one: string, few: string, many: string) {
  const mod10 = n % 10
  const mod100 = n % 100
  if (mod10 === 1 && mod100 !== 11) return one
  if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return few
  return many
}

export const CATEGORY_LABELS: Record<string, string> = {
  electronics: 'Электроника',
  beauty: 'Косметика',
  clothes: 'Одежда',
  home: 'Дом',
  marketplace: 'Маркетплейсы',
  sport: 'Спорт',
  kids: 'Детям',
  other: 'Другое',
}

export const LISTING_STATUS: Record<string, { label: string; tone: Tone }> = {
  draft: { label: 'Черновик', tone: 'neutral' },
  on_check: { label: 'На проверке', tone: 'primary' },
  active: { label: 'Активно', tone: 'trust' },
  reserved: { label: 'Бронь', tone: 'neutral' },
  sold: { label: 'Продано', tone: 'ink' },
  rejected: { label: 'Отклонено', tone: 'danger' },
  withdrawn: { label: 'Снято', tone: 'neutral' },
  expired: { label: 'Истекло', tone: 'warning' },
}

export const DEAL_STATUS: Record<string, { label: string; tone: Tone }> = {
  reserved: { label: 'Бронь', tone: 'neutral' },
  paid: { label: 'Деньги удерживаются', tone: 'trust' },
  completed: { label: 'Завершена', tone: 'ink' },
  disputed: { label: 'Спор', tone: 'danger' },
  refunded: { label: 'Возврат', tone: 'warning' },
  cancelled: { label: 'Отменена', tone: 'neutral' },
}

export const DISPUTE_STATUS: Record<string, { label: string; tone: Tone }> = {
  open: { label: 'Открыт', tone: 'danger' },
  waiting_seller: { label: 'Ждём продавца', tone: 'warning' },
  in_review: { label: 'На разборе', tone: 'primary' },
  resolved: { label: 'Решён', tone: 'ink' },
}

export const DISPUTE_REASON: Record<string, string> = {
  redeemed: 'Код уже погашен',
  invalid: 'Код неверный',
  lower_balance: 'Остаток меньше заявленного',
  other: 'Другое',
}

export const RESOLUTION: Record<string, string> = {
  buyer: 'В пользу покупателя',
  seller: 'В пользу продавца',
  partial: 'Частичный возврат',
}

export const ROLE_LABELS: Record<string, string> = {
  user: 'Пользователь',
  moderator: 'Модератор',
  admin: 'Администратор',
}

export const USER_STATUS: Record<string, { label: string; tone: Tone }> = {
  active: { label: 'Активен', tone: 'trust' },
  warned: { label: 'Предупреждён', tone: 'warning' },
  blocked: { label: 'Заблокирован', tone: 'danger' },
}

export const ACTION_LABELS: Record<string, string> = {
  'code.revealed': 'Код показан покупателю',
  'code.viewed_by_moderator': 'Код открыт модератором',
  'listing.created': 'Объявление создано',
  'listing.approved': 'Объявление одобрено',
  'listing.rejected': 'Объявление отклонено',
  'listing.reserved': 'Объявление забронировано',
  'listing.taken': 'Взято в работу',
  'listing.withdrawn': 'Снято с продажи',
  'listing.price_changed': 'Цена изменена',
  'listing.duplicate_code': 'Попытка разместить дубль',
  'listing.sent_to_moderation': 'Передано модератору',
  'listing.balance_mismatch': 'Остаток не совпал с API',
  'listing.expired': 'Срок истёк',
  'deal.reserved': 'Бронь создана',
  'deal.paid': 'Оплата удержана',
  'deal.completed': 'Сделка завершена',
  'deal.cancelled': 'Бронь отменена',
  'deal.disputed': 'Открыт спор',
  'dispute.opened': 'Спор открыт',
  'dispute.message': 'Сообщение в споре',
  'dispute.resolved': 'Спор решён',
  'dispute.recheck': 'Повторный запрос в магазин',
  'dispute.store_rechecked': 'Ответ API магазина',
  'dispute.viewed': 'Спор открыт модератором',
  'dispute.seller_timeout': 'Продавец не ответил вовремя',
  'payout.created': 'Выплата создана',
  'payout.sent': 'Выплата отправлена',
  'payout.succeeded': 'Выплата прошла',
  'payout.failed': 'Выплата не прошла',
  'settings.changed': 'Настройки изменены',
  'store.created': 'Магазин добавлен',
  'store.updated': 'Магазин изменён',
  'user.blocked': 'Пользователь заблокирован',
  'user.unblocked': 'Блокировка снята',
  'user.warned': 'Предупреждение',
  'user.role_changed': 'Роль изменена',
  'user.registered': 'Регистрация',
  'auth.login': 'Вход',
  'refund.succeeded': 'Возврат покупателю прошёл',
  'payment.declined': 'Банк отклонил оплату',
  'payment.late_refunded': 'Поздняя оплата возвращена',
  'payment.retried': 'Повторная попытка оплаты',
  'payout_method.bound': 'Карта для выплат привязана',
  'payout_method.removed': 'Карта для выплат удалена',
  'store.integration_tested': 'Проверка интеграции магазина',
  'user.block_requested': 'Запрошена блокировка',
  'review.created': 'Оставлен отзыв',
  'review.published': 'Отзыв опубликован',
  'review.removed': 'Отзыв удалён',
  'listing.api_balance_accepted': 'Продавец принял остаток по API',
  'session.token_reuse': 'Повторное использование refresh-токена',
  'auth.locked': 'Вход заблокирован на 15 минут',
  'auth.password_reset': 'Пароль сброшен',
  'email.verified': 'E-mail подтверждён',
  'phone.code_sent': 'Отправлен SMS-код',
  'phone.verified': 'Телефон подтверждён',
}

export type Tone = 'primary' | 'trust' | 'warning' | 'danger' | 'neutral' | 'ink'
