export type StoreCategory = 'electronics' | 'beauty' | 'clothes' | 'home' | 'marketplace' | 'sport' | 'kids' | 'other'

export interface Store {
  id: string
  name: string
  category: StoreCategory
  logo_url: string | null
  brand_color: string | null
  has_pin: boolean
  auto_verification: boolean
}

export interface StoreAdmin extends Store {
  slug: string
  code_pattern: string | null
  integration: string | null
  has_credentials: boolean
  balance_check_url: string | null
  is_active: boolean
}

export interface PublicUser {
  id: string
  display_name: string
  rating: number | null
  reviews_count: number
  deals_count: number
  phone_verified: boolean
  member_since: string
}

export interface ListingCard {
  id: string
  store: Store
  face_value: number
  balance: number
  price: number
  discount_percent: number
  savings: number
  expires_on: string
  days_to_expiry: number
  status: string
  verification: { method: 'api' | 'moderator'; verified_at: string } | null
  seller: PublicUser
  reserved_until: string | null
}

export interface MyListing extends ListingCard {
  commission_rate: number
  commission: number
  payout_amount: number
  reject_reason: string | null
  api_balance: number | null
  manual_check: boolean
  views_count: number
  created_at: string
  taken_by: string | null
  taken_until: string | null
}

export interface Page<T> {
  items: T[]
  next_cursor: string | null
}

export interface CatalogPage extends Page<ListingCard> {
  total: number
}

export interface Me {
  id: string
  email: string
  phone: string | null
  phone_verified: boolean
  display_name: string
  role: 'user' | 'moderator' | 'admin'
  status: string
  rating: number | null
  reviews_count: number
  deals_count: number
  notify_push: boolean
  notify_email: boolean
  referral_code: string | null
  commission_discounts: number
  unread_notifications: number | null
  payout_card_mask: string | null
}

export interface Tokens {
  access_token: string
  access_expires_in: number
  refresh_token: string | null
}

export interface QueueItem {
  listing: MyListing
  seller_email: string
  taken_by_name: string | null
  taken_by_me: boolean
}

export interface DisputeListItem {
  id: string
  deal_id: string
  deal_number: number
  reason: string
  status: string
  seller_deadline: string
  created_at: string
  resolution: string | null
  amount: number
  store_name: string
  buyer_name: string
  seller_name: string
  hint: string | null
}

export interface DisputeMessage {
  id: string
  author_role: 'buyer' | 'seller' | 'moderator' | 'system'
  author_name: string
  text: string
  attachments: string[]
  created_at: string
}

export interface StoreCheckResult {
  status: string
  balance: number | null
  last_redeemed_at: string | null
  checked_at: string | null
  hint?: string
  hint_text?: string
}

export interface Dispute {
  id: string
  deal_id: string
  deal_number: number
  reason: string
  status: string
  seller_deadline: string
  store_check_result: StoreCheckResult | null
  resolution: string | null
  refund_amount: number | null
  resolution_text: string | null
  created_at: string
  resolved_at: string | null
  messages: DisputeMessage[]
}

export interface AuditEntry {
  id: number
  at: string
  action: string
  entity_type: string
  entity_id?: string | null
  actor_name: string
  actor_role?: string | null
  actor_email?: string | null
  details: Record<string, unknown>
}

export interface DisputeDetail {
  dispute: Dispute
  deal: { id: string; number: number; status: string; amount: number; commission: number; code_revealed_at: string | null; confirm_deadline: string | null; created_at: string }
  listing: MyListing
  buyer: PublicUser
  seller: PublicUser
  buyer_disputes: number
  seller_disputes: number
  audit: AuditEntry[]
}

export interface AdminUser {
  id: string
  email: string
  phone: string | null
  phone_verified: boolean
  display_name: string
  role: 'user' | 'moderator' | 'admin'
  status: 'active' | 'warned' | 'blocked'
  blocked_until: string | null
  block_reason: string | null
  rating: number | null
  reviews_count: number
  disputes_lost: number
  listings_hidden: boolean
  created_at: string
}

export interface AdminUserCard extends AdminUser {
  deals_count: number
  active_listings: number
  deals: { id: string; number: number; status: string; amount: number; created_at: string; store: string; role: string }[]
  disputes: { id: string; deal_number: number; status: string; resolution: string; role: string; created_at: string }[]
  reviews: { score: number; text: string; hidden: boolean; created_at: string; author: string }[]
  complaints: { action: string; at: string; actor: string; details: Record<string, unknown> }[]
  sessions: { id: string; device_name: string | null; ip: string | null; created_at: string }[]
  devices: { platform: string; updated_at: string }[]
}

export interface Settings {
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

export interface Report {
  deals_completed: number
  deals_created: number
  deals_cancelled: number
  turnover: number
  commission: number
  refunded: number
  disputes_opened: number
  disputes_for_buyer: number
  disputes_for_seller: number
  listings_created: number
  listings_rejected: number
  users_registered: number
  by_day: { day: string; deals: number; turnover: number; commission: number }[]
}

export interface ModerationReview {
  id: string
  score: number
  text: string
  created_at: string
  author: string
  target: string
  deal_number: number
}

export interface Deal {
  id: string
  number: number
  listing: MyListing
  role: 'buyer' | 'seller'
  status: string
  amount: number
  commission: number | null
  payout_amount: number | null
  payout_status: string | null
  reserved_until: string | null
  code_revealed_at: string | null
  confirm_deadline: string | null
  completed_at: string | null
  completion_type: string | null
  payment: { confirmation_url: string | null; status: string | null } | null
  dispute_id: string | null
  dispute_status: string | null
  counterparty: PublicUser | null
  can_review: boolean
  review_left: boolean
  created_at: string
}

export interface CodeView {
  code: string | null
  pin: string | null
  file_url: string | null
  confirm_deadline: string | null
}

export interface PriceHint {
  median_discount_percent: number | null
  sales_count: number
  median_days_to_sell: number | null
}

export interface CreateListingResult {
  id: string
  status: string
  commission: number
  payout_amount: number
  commission_rate: number
}

export interface PayoutMethod {
  id: string
  card_mask: string
  is_default: boolean
}

export interface Payout {
  id: string
  deal_id: string | null
  deal_number: number | null
  amount: number
  card_mask: string | null
  status: string
  attempts: number
  last_error: string | null
  created_at: string
}

export interface Referral {
  code: string
  link: string
  invited_count: number
  rewarded_count: number
  rewards_available: number
}

export interface SessionInfo {
  id: string
  device_name: string | null
  ip: string | null
  created_at: string
  current: boolean
}

export interface AppNotification {
  id: string
  type: string
  title: string
  body: string
  payload: Record<string, unknown>
  read_at: string | null
  created_at: string
}
