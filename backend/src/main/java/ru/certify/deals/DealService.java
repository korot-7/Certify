package ru.certify.deals;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ru.certify.audit.AuditService;
import ru.certify.common.Cursor;
import ru.certify.common.Errors;
import ru.certify.common.Money;
import ru.certify.common.PageResponse;
import ru.certify.common.Time;
import ru.certify.crypto.CryptoService;
import ru.certify.listings.ListingRow;
import ru.certify.listings.ListingService;
import ru.certify.listings.ListingViews;
import ru.certify.notify.NotificationService;
import ru.certify.payments.PaymentProvider;
import ru.certify.payments.PaymentService;
import ru.certify.payments.PayoutService;
import ru.certify.security.AuthUser;
import ru.certify.settings.SettingsService;
import ru.certify.storage.FileTokenService;
import ru.certify.users.UserRow;
import ru.certify.users.UserService;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class DealService {

    private final JdbcClient jdbc;
    private final UserService users;
    private final ListingService listings;
    private final SettingsService settings;
    private final PaymentService payments;
    private final PaymentProvider provider;
    private final PayoutService payouts;
    private final CryptoService crypto;
    private final FileTokenService files;
    private final AuditService audit;
    private final NotificationService notifications;
    private final TransactionTemplate tx;

    public DealService(JdbcClient jdbc, UserService users, ListingService listings, SettingsService settings,
                       PaymentService payments, PaymentProvider provider, PayoutService payouts, CryptoService crypto,
                       FileTokenService files, AuditService audit, NotificationService notifications,
                       TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.users = users;
        this.listings = listings;
        this.settings = settings;
        this.payments = payments;
        this.provider = provider;
        this.payouts = payouts;
        this.crypto = crypto;
        this.files = files;
        this.audit = audit;
        this.notifications = notifications;
        this.tx = tx;
    }

    public Optional<DealRow> find(UUID id) {
        return jdbc.sql(DealRow.SELECT + " WHERE d.id = :id").param("id", id).query(DealRow::map).optional();
    }

    public DealRow get(UUID id) {
        return find(id).orElseThrow(Errors::notFound);
    }

    public DealRow forParty(UUID userId, UUID dealId) {
        DealRow deal = get(dealId);
        if (deal.roleOf(userId) == null) {
            throw Errors.notFound();
        }
        return deal;
    }

    public DealView view(DealRow deal, UUID viewerId) {
        String role = deal.roleOf(viewerId);
        ListingViews.ListingCard card = ListingViews.card(listings.get(deal.listingId()), listings.zone());
        boolean seller = "seller".equals(role);
        Map<String, Object> payment = null;
        if ("buyer".equals(role) && "reserved".equals(deal.status())) {
            payment = payments.forDeal(deal.id())
                    .map(p -> {
                        Map<String, Object> m = new HashMap<>();
                        m.put("confirmation_url", p.confirmationUrl());
                        m.put("status", p.status());
                        return m;
                    }).orElse(null);
        }
        String payoutStatus = seller ? jdbc.sql("SELECT status::text FROM payouts WHERE deal_id = :d").param("d", deal.id())
                .query(String.class).optional().orElse(null) : null;
        UUID counterpartyId = seller ? deal.buyerId() : deal.sellerId();
        boolean reviewLeft = role != null && jdbc.sql("SELECT count(*) FROM reviews WHERE deal_id = :d AND author_id = :a")
                .param("d", deal.id()).param("a", viewerId).query(Integer.class).single() > 0;
        boolean closed = "completed".equals(deal.status()) || "refunded".equals(deal.status());
        boolean canReview = role != null && closed && !reviewLeft && deal.completedAt() != null
                && deal.completedAt().plusDays(14).isAfter(Time.now());
        return new DealView(deal.id(), deal.number(), card, role, deal.status(), deal.amount(),
                seller ? deal.commission() : null, seller ? deal.amount() - deal.commission() : null, payoutStatus,
                deal.reservedUntil(), deal.codeRevealedAt(), deal.confirmDeadline(), deal.completedAt(),
                deal.completionType(), payment, deal.disputeId(), deal.disputeStatus(),
                users.publicUser(counterpartyId), canReview, reviewLeft, deal.createdAt());
    }

    @Transactional
    public DealView create(AuthUser auth, UUID listingId, String idempotencyKey, String returnUrl) {
        UUID key;
        try {
            key = UUID.fromString(idempotencyKey.trim());
        } catch (IllegalArgumentException e) {
            throw Errors.badRequest("bad_idempotency_key", "Idempotency-Key должен быть UUID");
        }
        Optional<DealRow> existing = jdbc.sql(DealRow.SELECT + " WHERE d.idempotency_key = :k").param("k", key)
                .query(DealRow::map).optional();
        if (existing.isPresent()) {
            if (!existing.get().buyerId().equals(auth.id())) {
                throw Errors.conflict("idempotency_conflict", "Ключ идемпотентности уже использован");
            }
            return view(existing.get(), auth.id());
        }
        UserRow buyer = users.requireTrader(auth.id());
        if (listingId == null) {
            throw Errors.unprocessable("listing_required", "Не указан сертификат");
        }
        ListingRow listing = listings.get(listingId);
        if (listing.sellerId().equals(buyer.id())) {
            throw Errors.unprocessable("own_listing", "Нельзя купить свой сертификат");
        }
        int limit = settings.dailyPurchaseLimit();
        int today = jdbc.sql("SELECT count(*) FROM deals WHERE buyer_id = :b AND created_at > now() - interval '24 hours' AND status <> 'cancelled'")
                .param("b", buyer.id()).query(Integer.class).single();
        if (today >= limit) {
            throw Errors.tooMany("daily_limit_reached", "Не больше " + limit + " покупок в сутки", Map.of("limit", limit));
        }
        Optional<UUID> activeReservation = jdbc.sql("SELECT id FROM deals WHERE buyer_id = :b AND status = 'reserved' LIMIT 1")
                .param("b", buyer.id()).query(UUID.class).optional();
        if (activeReservation.isPresent()) {
            throw Errors.conflict("active_reservation_exists", "Сначала оплатите или отмените текущую бронь",
                    Map.of("deal_id", activeReservation.get().toString()));
        }
        int reserved = jdbc.sql("""
                        UPDATE listings SET status = 'reserved', updated_at = now()
                        WHERE id = :id AND status = 'active' AND expires_on >= :today
                        """).param("id", listingId).param("today", LocalDate.now(listings.zone())).update();
        if (reserved == 0) {
            throw Errors.conflict("listing_not_available", "Сертификат только что купили или забронировали",
                    Map.of("listing_id", listingId.toString()));
        }
        long commission = Money.commission(listing.price(), listing.commissionRate());
        OffsetDateTime reservedUntil = Time.now().plusMinutes(settings.reservationMinutes());
        record Created(UUID id, long number) {
        }
        Created created;
        try {
            created = jdbc.sql("""
                            INSERT INTO deals (listing_id, buyer_id, seller_id, amount, commission, reserved_until, idempotency_key)
                            VALUES (:l, :b, :s, :a, :c, :r, :k) RETURNING id, number
                            """)
                    .param("l", listingId).param("b", buyer.id()).param("s", listing.sellerId())
                    .param("a", listing.price()).param("c", commission).param("r", reservedUntil).param("k", key)
                    .query((rs, i) -> new Created(rs.getObject(1, UUID.class), rs.getLong(2))).single();
        } catch (DuplicateKeyException e) {
            throw Errors.conflict("listing_not_available", "Сертификат только что купили или забронировали");
        }
        payments.createForDeal(created.id(), listing.price(), created.number(), safeReturnUrl(returnUrl));
        audit.log(buyer.id(), "deal.reserved", "deal", created.id(), Map.of("listing_id", listingId.toString(), "amount", listing.price()));
        audit.log(buyer.id(), "listing.reserved", "listing", listingId, Map.of("deal_id", created.id().toString()));
        return view(get(created.id()), buyer.id());
    }

    private String safeReturnUrl(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        if (url.startsWith("certify://") || url.startsWith("http://localhost") || url.startsWith("https://")) {
            return url;
        }
        return null;
    }

    public PageResponse<DealView> mine(UUID userId, String role, String status, Integer limitParam, String cursor) {
        int limit = Cursor.limit(limitParam);
        int offset = Cursor.offset(cursor);
        String column = "seller".equals(role) ? "d.seller_id" : "d.buyer_id";
        String sql = DealRow.SELECT + " WHERE " + column + " = :u"
                + (status != null ? " AND d.status = CAST(:st AS deal_status)" : "")
                + " ORDER BY d.created_at DESC LIMIT :lim OFFSET :off";
        var spec = jdbc.sql(sql).param("u", userId).param("lim", limit + 1).param("off", offset);
        if (status != null) {
            spec = spec.param("st", status);
        }
        List<DealRow> rows = spec.query(DealRow::map).list();
        return Cursor.page(rows, offset, limit, d -> view(d, userId));
    }

    public record CodeView(String code, String pin, String fileUrl, OffsetDateTime confirmDeadline) {
    }

    @Transactional
    public CodeView code(UUID userId, UUID dealId) {
        DealRow deal = forParty(userId, dealId);
        if (!deal.buyerId().equals(userId)) {
            throw Errors.forbidden("buyer_only", "Код видит только покупатель");
        }
        if (!List.of("paid", "disputed", "completed").contains(deal.status())) {
            throw Errors.conflict("code_not_available", "Код станет доступен после оплаты");
        }
        ListingRow listing = listings.get(deal.listingId());
        CryptoService.CodeSecret secret = listing.codeCiphertext() == null ? null
                : crypto.openCode(listing.codeCiphertext(), listing.codeDekEnc());
        if (deal.codeRevealedAt() == null) {
            jdbc.sql("UPDATE deals SET code_revealed_at = now() WHERE id = :id AND code_revealed_at IS NULL").param("id", dealId).update();
        }
        audit.log(userId, "code.revealed", "deal", dealId, Map.of("listing_id", listing.id().toString()));
        String fileUrl = listing.fileKey() == null ? null : files.downloadUrl(listing.fileKey(), Duration.ofMinutes(5));
        return new CodeView(secret == null ? null : secret.code(), secret == null ? null : secret.pin(), fileUrl,
                deal.confirmDeadline());
    }

    @Transactional
    public DealView confirm(UUID userId, UUID dealId) {
        DealRow deal = forParty(userId, dealId);
        if (!deal.buyerId().equals(userId)) {
            throw Errors.forbidden("buyer_only", "Подтвердить может только покупатель");
        }
        if ("completed".equals(deal.status())) {
            return view(deal, userId);
        }
        if (!"paid".equals(deal.status())) {
            throw Errors.conflict("deal_not_paid", "Подтвердить можно только оплаченную сделку без спора");
        }
        complete(deal, "buyer_confirmed", userId, deal.commission(), deal.amount() - deal.commission(), "paid");
        return view(get(dealId), userId);
    }

    public void complete(DealRow deal, String completionType, UUID actorId, long commission, long payoutAmount,
                         String fromStatus) {
        int updated = jdbc.sql("""
                        UPDATE deals SET status = 'completed', completed_at = now(),
                               completion_type = CAST(:t AS completion_type), commission = :c
                        WHERE id = :id AND status = CAST(:from AS deal_status)
                        """)
                .param("t", completionType).param("c", commission).param("id", deal.id()).param("from", fromStatus).update();
        if (updated == 0) {
            throw Errors.conflict("deal_state_changed", "Статус сделки уже изменился");
        }
        jdbc.sql("UPDATE listings SET status = 'sold', updated_at = now() WHERE id = :id").param("id", deal.listingId()).update();
        payments.capture(deal.id());
        audit.log(actorId, "deal.completed", "deal", deal.id(), Map.of("type", completionType, "payout", payoutAmount));
        UUID payoutId = payouts.create(deal.id(), deal.sellerId(), payoutAmount);
        payouts.process(payoutId);
        rewardReferral(deal.buyerId());
        rewardReferral(deal.sellerId());
        Map<String, Object> payload = Map.of("deal_id", deal.id().toString());
        String sellerText = switch (completionType) {
            case "auto" -> "Покупатель не открыл спор за отведённое время — сделка закрыта автоматически";
            case "dispute" -> "Спор по сделке решён, выплата " + Money.rub(payoutAmount) + " отправляется";
            default -> "Покупатель подтвердил, что код сработал";
        };
        notifications.notify(deal.sellerId(), "deal.completed", "Сделка № " + deal.number() + " завершена", sellerText, payload);
        notifications.notify(deal.buyerId(), "deal.completed", "Сделка № " + deal.number() + " завершена",
                "Оцените продавца — это поможет другим покупателям", payload);
    }

    private void rewardReferral(UUID userId) {
        int completed = jdbc.sql("SELECT count(*) FROM deals WHERE (buyer_id = :u OR seller_id = :u) AND status = 'completed'")
                .param("u", userId).query(Integer.class).single();
        if (completed != 1) {
            return;
        }
        Optional<UUID> inviter = jdbc.sql("""
                        UPDATE referrals SET rewarded_at = now() WHERE invitee_id = :u AND rewarded_at IS NULL RETURNING inviter_id
                        """).param("u", userId).query(UUID.class).optional();
        inviter.ifPresent(id -> {
            jdbc.sql("UPDATE users SET commission_discounts = commission_discounts + 1 WHERE id = :id").param("id", id).update();
            audit.system("referral.rewarded", "user", id, Map.of("invitee", userId.toString()));
            notifications.notify(id, "referral.rewarded", "Скидка на комиссию",
                    "Ваш друг завершил первую сделку — следующая продажа с комиссией 5% вместо 10%", Map.of());
        });
    }

    @Transactional
    public DealView retryPayment(UUID userId, UUID dealId, String returnUrl) {
        DealRow deal = forParty(userId, dealId);
        if (!deal.buyerId().equals(userId)) {
            throw Errors.forbidden("buyer_only", "Оплатить может только покупатель");
        }
        if (!"reserved".equals(deal.status()) || deal.reservedUntil() == null || deal.reservedUntil().isBefore(Time.now())) {
            throw Errors.conflict("reservation_expired", "Бронь уже не действует");
        }
        PaymentService.PaymentRow current = payments.forDeal(deal.id()).orElse(null);
        if (current == null || "failed".equals(current.status())) {
            payments.createForDeal(deal.id(), deal.amount(), deal.number(), safeReturnUrl(returnUrl));
            audit.log(userId, "payment.retried", "deal", deal.id(), Map.of());
        }
        return view(get(deal.id()), userId);
    }

    @Transactional
    public DealView cancel(UUID userId, UUID dealId) {
        DealRow deal = forParty(userId, dealId);
        if (!deal.buyerId().equals(userId)) {
            throw Errors.forbidden("buyer_only", "Отменить бронь может только покупатель");
        }
        if (!"reserved".equals(deal.status())) {
            throw Errors.conflict("deal_not_reserved", "Отменить можно только неоплаченную бронь");
        }
        cancelReservation(deal, userId, "buyer_cancelled");
        return view(get(dealId), userId);
    }

    private boolean cancelReservation(DealRow deal, UUID actorId, String reason) {
        int updated = jdbc.sql("UPDATE deals SET status = 'cancelled' WHERE id = :id AND status = 'reserved'")
                .param("id", deal.id()).update();
        if (updated == 0) {
            return false;
        }
        jdbc.sql("""
                        UPDATE listings SET status = CASE WHEN expires_on >= :today THEN 'active'::listing_status ELSE 'expired'::listing_status END,
                               updated_at = now()
                        WHERE id = :id AND status = 'reserved'
                        """).param("today", LocalDate.now(listings.zone())).param("id", deal.listingId()).update();
        payments.cancel(deal.id());
        audit.log(actorId, "deal.cancelled", "deal", deal.id(), Map.of("reason", reason));
        return true;
    }

    @Transactional
    public void onPaymentHeld(String providerPaymentId) {
        PaymentProvider.ProviderPayment verified = provider.getPayment(providerPaymentId).orElse(null);
        if (verified == null || !("waiting_for_capture".equals(verified.status()) || "succeeded".equals(verified.status()))) {
            return;
        }
        PaymentService.PaymentRow payment = payments.byProviderId(providerPaymentId).orElse(null);
        if (payment == null || !"pending".equals(payment.status())) {
            return;
        }
        DealRow deal = get(payment.dealId());
        OffsetDateTime deadline = Time.now().plusHours(settings.confirmWindowHours());
        int updated = jdbc.sql("UPDATE deals SET status = 'paid', confirm_deadline = :d WHERE id = :id AND status = 'reserved'")
                .param("d", deadline).param("id", deal.id()).update();
        if (updated == 0) {
            provider.cancel(providerPaymentId);
            payments.setStatus(payment.id(), "refunded");
            audit.system("payment.late_refunded", "deal", deal.id(), Map.of("provider_payment_id", providerPaymentId));
            notifications.notify(deal.buyerId(), "deal.payment_late", "Бронь уже истекла",
                    "Оплата пришла после окончания брони — деньги вернутся на карту", Map.of("deal_id", deal.id().toString()));
            return;
        }
        payments.setStatus(payment.id(), "held");
        audit.system("deal.paid", "deal", deal.id(), Map.of("provider_payment_id", providerPaymentId, "amount", deal.amount()));
        Map<String, Object> payload = Map.of("deal_id", deal.id().toString());
        notifications.notify(deal.sellerId(), "deal.paid", "Сертификат оплачен",
                "Сертификат оплачен, ждём подтверждения покупателя", payload);
        notifications.notify(deal.buyerId(), "deal.paid", "Оплата прошла — код доступен",
                Money.rub(deal.amount()) + " удерживаются до проверки. У вас " + settings.confirmWindowHours()
                        + " часа, чтобы проверить код", payload);
    }

    public void onPaymentCanceled(String providerPaymentId) {
        PaymentService.PaymentRow payment = payments.byProviderId(providerPaymentId).orElse(null);
        if (payment == null) {
            return;
        }
        DealRow deal = get(payment.dealId());
        if ("pending".equals(payment.status())) {
            payments.setStatus(payment.id(), "failed");
        }
        audit.system("payment.declined", "deal", deal.id(), Map.of("provider_payment_id", providerPaymentId));
        if ("reserved".equals(deal.status())) {
            notifications.notify(deal.buyerId(), "deal.payment_declined", "Оплата не прошла",
                    "Банк отклонил оплату. Бронь действует до конца таймера — попробуйте ещё раз",
                    Map.of("deal_id", deal.id().toString()));
        }
    }

    public void onRefundSucceeded(String refundId) {
        provider.getRefund(refundId).ifPresent(refund -> payments.byProviderId(refund.paymentId())
                .ifPresent(p -> audit.system("refund.succeeded", "deal", p.dealId(), Map.of("amount", refund.amount()))));
    }

    public int expireReservations() {
        List<DealRow> expired = jdbc.sql(DealRow.SELECT + " WHERE d.status = 'reserved' AND d.reserved_until < now()")
                .query(DealRow::map).list();
        int count = 0;
        for (DealRow deal : expired) {
            if (Boolean.TRUE.equals(tx.execute(status -> cancelReservation(deal, null, "reservation_expired")))) {
                count++;
                notifications.notify(deal.buyerId(), "deal.cancelled", "Бронь истекла",
                        "Сделка № " + deal.number() + " не была оплачена вовремя — сертификат вернулся в каталог",
                        Map.of("deal_id", deal.id().toString()));
            }
        }
        return count;
    }

    public int autoComplete() {
        List<DealRow> due = jdbc.sql(DealRow.SELECT + " WHERE d.status = 'paid' AND d.confirm_deadline < now()")
                .query(DealRow::map).list();
        int count = 0;
        for (DealRow deal : due) {
            try {
                tx.executeWithoutResult(status -> complete(deal, "auto", null, deal.commission(),
                        deal.amount() - deal.commission(), "paid"));
                count++;
            } catch (Exception ignored) {
            }
        }
        return count;
    }
}
