-- Certify — схема базы данных (PostgreSQL 16), MVP
-- Деньги — bigint в копейках, время — timestamptz (UTC), идентификаторы — UUID.

CREATE EXTENSION IF NOT EXISTS pgcrypto;   -- gen_random_uuid()
CREATE EXTENSION IF NOT EXISTS pg_trgm;    -- поиск магазинов по названию

-- ---------- Перечисления ----------
CREATE TYPE user_role          AS ENUM ('user', 'moderator', 'admin');
CREATE TYPE user_status        AS ENUM ('active', 'warned', 'blocked');
CREATE TYPE store_category     AS ENUM ('electronics', 'beauty', 'clothes', 'home', 'marketplace', 'sport', 'kids', 'other');
CREATE TYPE listing_status     AS ENUM ('draft', 'on_check', 'active', 'reserved', 'sold', 'rejected', 'withdrawn', 'expired');
CREATE TYPE verification_method AS ENUM ('api', 'moderator');
CREATE TYPE deal_status        AS ENUM ('reserved', 'paid', 'completed', 'disputed', 'refunded', 'cancelled');
CREATE TYPE completion_type    AS ENUM ('buyer_confirmed', 'auto', 'dispute');
CREATE TYPE payment_status     AS ENUM ('pending', 'held', 'captured', 'refunded', 'failed');
CREATE TYPE payout_status      AS ENUM ('pending', 'sent', 'succeeded', 'failed');
CREATE TYPE dispute_reason     AS ENUM ('redeemed', 'invalid', 'lower_balance', 'other');
CREATE TYPE dispute_status     AS ENUM ('open', 'waiting_seller', 'in_review', 'resolved');
CREATE TYPE dispute_resolution AS ENUM ('buyer', 'seller', 'partial');
CREATE TYPE device_platform    AS ENUM ('ios', 'android');

-- ---------- Пользователи и доступ ----------
CREATE TABLE users (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    email              varchar(254) NOT NULL UNIQUE,
    email_verified_at  timestamptz,
    phone              varchar(16) UNIQUE,                 -- E.164
    phone_verified_at  timestamptz,
    password_hash      varchar(255) NOT NULL,              -- Argon2id
    display_name       varchar(50)  NOT NULL,
    role               user_role    NOT NULL DEFAULT 'user',
    status             user_status  NOT NULL DEFAULT 'active',
    blocked_until      timestamptz,
    block_reason       text,
    totp_secret_enc    bytea,                              -- только для сотрудников
    rating_avg         numeric(2,1),
    rating_count       integer      NOT NULL DEFAULT 0,
    notify_push        boolean      NOT NULL DEFAULT true,
    notify_email       boolean      NOT NULL DEFAULT true,
    referral_code      varchar(12)  NOT NULL UNIQUE,
    referred_by        uuid REFERENCES users(id),
    created_at         timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE sessions (
    id           uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash   char(64) NOT NULL UNIQUE,                  -- SHA-256 refresh-токена
    device_name  varchar(100),
    ip           inet,
    created_at   timestamptz NOT NULL DEFAULT now(),
    expires_at   timestamptz NOT NULL,
    revoked_at   timestamptz,
    replaced_by  uuid REFERENCES sessions(id)                -- ротация токенов
);
CREATE INDEX sessions_user_idx ON sessions(user_id) WHERE revoked_at IS NULL;

CREATE TABLE payout_methods (
    id              uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id         uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider_token  varchar(255) NOT NULL,                  -- токен карты ЮKassa
    card_mask       varchar(20)  NOT NULL,                  -- •••• 4417
    is_default      boolean      NOT NULL DEFAULT true,
    created_at      timestamptz  NOT NULL DEFAULT now()
);

CREATE TABLE referrals (
    inviter_id   uuid NOT NULL REFERENCES users(id),
    invitee_id   uuid PRIMARY KEY REFERENCES users(id),
    rewarded_at  timestamptz
);

CREATE TABLE devices (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    platform    device_platform NOT NULL,
    push_token  text NOT NULL UNIQUE,
    updated_at  timestamptz NOT NULL DEFAULT now()
);

-- ---------- Справочник и объявления ----------
CREATE TABLE stores (
    id                 uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name               varchar(100) NOT NULL,
    slug               varchar(100) NOT NULL UNIQUE,
    category           store_category NOT NULL,
    logo_url           text,
    code_pattern       varchar(200),
    has_pin            boolean NOT NULL DEFAULT false,
    integration        varchar(50),                         -- имя адаптера API или NULL
    integration_secret_enc bytea,
    balance_check_url  text,
    is_active          boolean NOT NULL DEFAULT true
);
CREATE INDEX stores_name_trgm ON stores USING gin (name gin_trgm_ops);

CREATE TABLE listings (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    seller_id            uuid NOT NULL REFERENCES users(id),
    store_id             uuid NOT NULL REFERENCES stores(id),
    face_value           bigint NOT NULL CHECK (face_value BETWEEN 50000 AND 5000000),
    balance              bigint NOT NULL CHECK (balance > 0 AND balance <= face_value),
    price                bigint NOT NULL CHECK (price >= balance / 2 AND price <= balance),
    commission_rate      numeric(4,3) NOT NULL,
    expires_on           date NOT NULL,
    code_ciphertext      bytea,                             -- AES-256-GCM: nonce || ciphertext || tag
    code_dek_enc         bytea,                             -- ключ данных, зашифрованный в KMS
    code_fingerprint     char(64) UNIQUE,                   -- HMAC-SHA256 кода, поиск дублей
    file_key             text,
    status               listing_status NOT NULL DEFAULT 'draft',
    verification_method  verification_method,
    verified_at          timestamptz,
    reject_reason        text,
    taken_by             uuid REFERENCES users(id),         -- модератор, взявший в работу
    taken_until          timestamptz,
    boosted_until        timestamptz,
    views_count          integer NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now(),
    CHECK (code_ciphertext IS NOT NULL OR file_key IS NOT NULL)
);
CREATE INDEX listings_catalog_idx ON listings (store_id, price) WHERE status = 'active';
CREATE INDEX listings_expiry_idx  ON listings (expires_on)      WHERE status = 'active';
CREATE INDEX listings_seller_idx  ON listings (seller_id, status);
CREATE INDEX listings_queue_idx   ON listings (created_at)      WHERE status = 'on_check';

CREATE TABLE verifications (
    id            uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id    uuid NOT NULL REFERENCES listings(id),
    method        verification_method NOT NULL,
    result        varchar(20) NOT NULL,                      -- valid, mismatch, redeemed, not_found, error
    response      jsonb,
    moderator_id  uuid REFERENCES users(id),
    created_at    timestamptz NOT NULL DEFAULT now()
);

-- ---------- Сделки и деньги ----------
CREATE TABLE deals (
    id                uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    listing_id        uuid NOT NULL REFERENCES listings(id),
    buyer_id          uuid NOT NULL REFERENCES users(id),
    seller_id         uuid NOT NULL REFERENCES users(id),
    amount            bigint NOT NULL,
    commission        bigint NOT NULL,
    status            deal_status NOT NULL DEFAULT 'reserved',
    reserved_until    timestamptz NOT NULL,
    code_revealed_at  timestamptz,
    confirm_deadline  timestamptz,
    completed_at      timestamptz,
    completion_type   completion_type,
    idempotency_key   uuid NOT NULL UNIQUE,
    created_at        timestamptz NOT NULL DEFAULT now(),
    CHECK (buyer_id <> seller_id)
);
-- одна незавершённая сделка на объявление
CREATE UNIQUE INDEX deals_one_open_per_listing ON deals (listing_id)
    WHERE status IN ('reserved', 'paid', 'disputed');
CREATE INDEX deals_buyer_idx  ON deals (buyer_id, created_at DESC);
CREATE INDEX deals_seller_idx ON deals (seller_id, created_at DESC);
CREATE INDEX deals_timers_idx ON deals (status, reserved_until, confirm_deadline);

CREATE TABLE payments (
    id                   uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id              uuid NOT NULL REFERENCES deals(id),
    provider_payment_id  varchar(64) NOT NULL UNIQUE,
    status               payment_status NOT NULL DEFAULT 'pending',
    amount               bigint NOT NULL,
    refunded_amount      bigint NOT NULL DEFAULT 0,
    created_at           timestamptz NOT NULL DEFAULT now(),
    updated_at           timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE payouts (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id             uuid NOT NULL UNIQUE REFERENCES deals(id),
    payout_method_id    uuid REFERENCES payout_methods(id),
    provider_payout_id  varchar(64) UNIQUE,
    amount              bigint NOT NULL,
    status              payout_status NOT NULL DEFAULT 'pending',
    attempts            smallint NOT NULL DEFAULT 0,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now()
);

-- ---------- Споры и отзывы ----------
CREATE TABLE disputes (
    id                  uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id             uuid NOT NULL UNIQUE REFERENCES deals(id),
    reason              dispute_reason NOT NULL,
    status              dispute_status NOT NULL DEFAULT 'waiting_seller',
    store_check_result  jsonb,
    moderator_id        uuid REFERENCES users(id),
    resolution          dispute_resolution,
    refund_amount       bigint,
    resolution_text     text,
    seller_deadline     timestamptz NOT NULL,
    created_at          timestamptz NOT NULL DEFAULT now(),
    resolved_at         timestamptz
);

CREATE TABLE dispute_messages (
    id               uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    dispute_id       uuid NOT NULL REFERENCES disputes(id),
    author_id        uuid NOT NULL REFERENCES users(id),
    text             text NOT NULL,
    attachment_keys  text[] NOT NULL DEFAULT '{}',
    created_at       timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE reviews (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    deal_id     uuid NOT NULL REFERENCES deals(id),
    author_id   uuid NOT NULL REFERENCES users(id),
    target_id   uuid NOT NULL REFERENCES users(id),
    score       smallint NOT NULL CHECK (score BETWEEN 1 AND 5),
    text        varchar(500),
    is_hidden   boolean NOT NULL DEFAULT false,
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (deal_id, author_id)
);
CREATE INDEX reviews_target_idx ON reviews (target_id, created_at DESC);

-- ---------- Уведомления, настройки, журнал ----------
CREATE TABLE notifications (
    id          uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type        varchar(50) NOT NULL,
    payload     jsonb NOT NULL DEFAULT '{}',
    read_at     timestamptz,
    created_at  timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX notifications_user_idx ON notifications (user_id, created_at DESC);

CREATE TABLE settings (
    key         varchar(50) PRIMARY KEY,
    value       jsonb NOT NULL,
    updated_by  uuid REFERENCES users(id),
    updated_at  timestamptz NOT NULL DEFAULT now()
);
INSERT INTO settings (key, value) VALUES
    ('commission_rate', '0.10'),
    ('reservation_minutes', '15'),
    ('confirm_window_hours', '72'),
    ('seller_dispute_answer_hours', '48'),
    ('face_value_min', '50000'),
    ('face_value_max', '5000000'),
    ('price_min_share', '0.5'),
    ('min_days_to_expiry', '7'),
    ('daily_purchase_limit', '5'),
    ('expiry_reminder_days', '[14, 3]');

CREATE TABLE audit_log (
    id           bigserial PRIMARY KEY,
    at           timestamptz NOT NULL DEFAULT now(),
    actor_id     uuid REFERENCES users(id),                 -- NULL = система
    action       varchar(50) NOT NULL,                      -- code.revealed, listing.approved, settings.changed …
    entity_type  varchar(20) NOT NULL,
    entity_id    uuid,
    details      jsonb NOT NULL DEFAULT '{}'
);
CREATE INDEX audit_entity_idx ON audit_log (entity_type, entity_id, at);

-- ---------- После запуска: подписка Pro ----------
CREATE TABLE subscriptions (
    id                        uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id                   uuid NOT NULL UNIQUE REFERENCES users(id),
    status                    varchar(20) NOT NULL,          -- active, cancelled, past_due
    current_period_end        timestamptz NOT NULL,
    provider_subscription_id  varchar(64)
);

CREATE TABLE store_subscriptions (
    user_id   uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    store_id  uuid NOT NULL REFERENCES stores(id),
    PRIMARY KEY (user_id, store_id)
);

-- ---------- Права роли приложения ----------
-- Журнал только дописывается: приложение не может менять и удалять записи.
-- CREATE ROLE certify_app LOGIN PASSWORD '...';
-- GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO certify_app;
-- REVOKE UPDATE, DELETE ON audit_log FROM certify_app;
