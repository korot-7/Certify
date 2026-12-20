package ru.certify.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import ru.certify.auth.TotpService;
import ru.certify.common.Json;
import ru.certify.common.Money;
import ru.certify.config.AppProperties;
import ru.certify.crypto.CryptoService;
import ru.certify.users.UserService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

@Component
public class DemoSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoSeeder.class);
    private static final BigDecimal RATE = new BigDecimal("0.100");

    private final JdbcClient jdbc;
    private final PasswordEncoder encoder;
    private final CryptoService crypto;
    private final TotpService totp;
    private final AppProperties props;
    private final UserService users;
    private final TransactionTemplate tx;
    private final Random random = new Random(42);
    private ZoneId zone;
    private LocalDate today;

    public DemoSeeder(JdbcClient jdbc, PasswordEncoder encoder, CryptoService crypto, TotpService totp,
                      AppProperties props, UserService users, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.crypto = crypto;
        this.totp = totp;
        this.props = props;
        this.users = users;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!props.seedDemoData()) {
            return;
        }
        int existing = jdbc.sql("SELECT count(*) FROM users").query(Integer.class).single();
        if (existing > 0) {
            return;
        }
        zone = ZoneId.of(props.zone());
        today = LocalDate.now(zone);
        tx.executeWithoutResult(s -> seed());
        log.info("Demo data seeded");
    }

    private UUID user(String email, String password, String name, String role, String phone, String referral) {
        UUID id = jdbc.sql("""
                        INSERT INTO users (email, email_verified_at, phone, phone_verified_at, password_hash, display_name, role,
                                           referral_code, created_at)
                        VALUES (:e, now(), :p, CASE WHEN CAST(:p AS varchar) IS NULL THEN NULL ELSE now() END, :h, :n,
                                CAST(:r AS user_role), :ref, now() - interval '200 days')
                        RETURNING id
                        """)
                .param("e", email).param("p", phone).param("h", encoder.encode(password)).param("n", name).param("r", role)
                .param("ref", referral).query(UUID.class).single();
        if (!"user".equals(role)) {
            String secret = totp.newSecret();
            jdbc.sql("UPDATE users SET totp_secret_enc = :s WHERE id = :id").param("s", crypto.encryptSecret(secret)).param("id", id).update();
            log.info("TOTP secret for {}: {}", email, secret);
        }
        return id;
    }

    private UUID store(String name, String slug, String category, String color, String pattern, boolean pin, String integration,
                       String balanceUrl) {
        return jdbc.sql("""
                        INSERT INTO stores (name, slug, category, brand_color, code_pattern, has_pin, integration, balance_check_url)
                        VALUES (:n, :s, CAST(:c AS store_category), :color, :p, :pin, :i, :u) RETURNING id
                        """)
                .param("n", name).param("s", slug).param("c", category).param("color", color).param("p", pattern)
                .param("pin", pin).param("i", integration).param("u", balanceUrl).query(UUID.class).single();
    }

    private UUID listing(UUID seller, UUID store, String slug, long faceRub, long balanceRub, long priceRub, LocalDate expires,
                         String code, String pin, String status, String method, OffsetDateTime verifiedAt, boolean manual,
                         OffsetDateTime createdAt) {
        CryptoService.SealedCode sealed = crypto.sealCode(code, pin);
        return jdbc.sql("""
                        INSERT INTO listings (seller_id, store_id, face_value, balance, price, commission_rate, expires_on,
                                              code_ciphertext, code_dek_enc, code_fingerprint, status, verification_method,
                                              verified_at, manual_check, created_at, updated_at)
                        VALUES (:seller, :store, :face, :bal, :price, :rate, :exp, :ct, :dek, :fp, CAST(:st AS listing_status),
                                CAST(:m AS verification_method), :va, :manual, :ca, :ca)
                        RETURNING id
                        """)
                .param("seller", seller).param("store", store).param("face", faceRub * 100).param("bal", balanceRub * 100)
                .param("price", priceRub * 100).param("rate", RATE).param("exp", expires).param("ct", sealed.ciphertext())
                .param("dek", sealed.dekEncrypted()).param("fp", crypto.fingerprint(slug + ":" + code)).param("st", status)
                .param("m", method).param("va", verifiedAt).param("manual", manual).param("ca", createdAt)
                .query(UUID.class).single();
    }

    private OffsetDateTime at(int year, int month, int day, int hour, int minute) {
        return OffsetDateTime.of(year, month, day, hour, minute, 0, 0, ZoneOffset.ofHours(7));
    }

    private OffsetDateTime ago(int days, int hours) {
        return OffsetDateTime.now(ZoneOffset.UTC).minusDays(days).minusHours(hours);
    }

    private void seed() {
        UUID admin = user("admin@certify.local", "Admin12345!", "Администратор", "admin", null, "ADMIN1");
        UUID moderator = user("moderator@certify.local", "Moder12345!", "Ольга (модератор)", "moderator", null, "MODER1");
        UUID anastasia = user("anastasia@certify.local", "Demo12345!", "Анастасия", "user", "+79130000001", "ANA7K2");
        UUID ivan = user("ivan@certify.local", "Demo12345!", "Иван", "user", "+79130000002", "IVAN42");
        UUID maria = user("maria@certify.local", "Demo12345!", "Мария", "user", "+79130000003", "MARIA7");
        UUID petr = user("petr@certify.local", "Demo12345!", "Пётр", "user", "+79130000004", "PETR55");
        UUID olga = user("new@certify.local", "Demo12345!", "Новый пользователь", "user", null, "NEW777");
        jdbc.sql("UPDATE users SET referred_by = :a WHERE id = :o").param("a", anastasia).param("o", olga).update();
        jdbc.sql("INSERT INTO referrals (inviter_id, invitee_id) VALUES (:a, :o)").param("a", anastasia).param("o", olga).update();

        UUID card = jdbc.sql("""
                        INSERT INTO payout_methods (user_id, provider_token, card_mask, is_default) VALUES (:u, 'card_demo_anastasia', '•••• 4417', true)
                        RETURNING id
                        """).param("u", anastasia).query(UUID.class).single();
        jdbc.sql("INSERT INTO psp_objects (id, kind, status, data) VALUES ('card_demo_anastasia', 'card', 'active', CAST(:d AS jsonb))")
                .param("d", Json.write(Map.of("mask", "•••• 4417", "fail_payouts", false))).update();
        jdbc.sql("INSERT INTO payout_methods (user_id, provider_token, card_mask, is_default) VALUES (:u, 'card_demo_maria', '•••• 2025', true)")
                .param("u", maria).update();
        jdbc.sql("INSERT INTO psp_objects (id, kind, status, data) VALUES ('card_demo_maria', 'card', 'active', CAST(:d AS jsonb))")
                .param("d", Json.write(Map.of("mask", "•••• 2025", "fail_payouts", false))).update();

        UUID mvideo = store("М.Видео", "mvideo", "electronics", "#141826", "^MV-\\d{4}-\\d{4}-\\d{4}$", true, "demo_v1",
                "https://www.mvideo.ru/podarochnye-karty");
        UUID goldApple = store("Золотое Яблоко", "goldapple", "beauty", "#8A6A1E", null, false, null,
                "https://goldapple.ru/giftcards");
        UUID sportmaster = store("Спортмастер", "sportmaster", "sport", "#2453B8", null, false, "demo_v1",
                "https://www.sportmaster.ru/giftcards/");
        UUID letual = store("Летуаль", "letual", "beauty", "#5B2B8C", null, false, null, "https://www.letu.ru/giftcard");
        UUID ozon = store("Ozon", "ozon", "marketplace", "#005BFF", null, false, "demo_v1", "https://www.ozon.ru/giftcard/");
        UUID dns = store("DNS", "dns", "electronics", "#F26B21", null, true, null, "https://www.dns-shop.ru/giftcard/");
        UUID detmir = store("Детский мир", "detmir", "kids", "#1F6FD1", null, false, "demo_v1", "https://www.detmir.ru/giftcard/");
        UUID hoff = store("Hoff", "hoff", "home", "#E30613", null, false, null, "https://hoff.ru/giftcard/");
        UUID lamoda = store("Lamoda", "lamoda", "clothes", "#1A1A1A", null, false, "demo_v1", "https://www.lamoda.ru/giftcard/");
        UUID wb = store("Wildberries", "wildberries", "marketplace", "#A73AFD", null, false, null, "https://www.wildberries.ru/giftcard");

        listing(anastasia, mvideo, "mvideo", 10000, 10000, 8500, LocalDate.of(2027, 3, 31), "MV-4421-8890-1173", "5521",
                "active", "api", at(2026, 12, 5, 10, 12), false, ago(16, 3));
        listing(maria, goldApple, "goldapple", 10000, 10000, 8800, LocalDate.of(2027, 2, 14), "GA-77120-55531", null,
                "active", "moderator", ago(6, 2), false, ago(7, 0));
        listing(petr, sportmaster, "sportmaster", 5000, 5000, 4100, today.plusDays(5), "SM-5000-88120-4471", null,
                "active", "api", ago(10, 1), false, ago(10, 2));
        listing(anastasia, letual, "letual", 4000, 4000, 3500, LocalDate.of(2027, 4, 30), "LT-400011-2290", null,
                "active", "moderator", ago(4, 5), false, ago(5, 1));
        listing(maria, ozon, "ozon", 3000, 3000, 2700, LocalDate.of(2027, 6, 30), "OZ-3000-11223344", null,
                "active", "api", ago(2, 1), false, ago(2, 2));
        listing(petr, dns, "dns", 15000, 15000, 12900, LocalDate.of(2027, 5, 20), "DNS-150-998877", "8812",
                "active", "moderator", ago(3, 3), false, ago(3, 6));
        listing(anastasia, hoff, "hoff", 7000, 7000, 6100, LocalDate.of(2027, 1, 31), "HF-7000-55410", null,
                "active", "moderator", ago(8, 1), false, ago(8, 4));
        listing(maria, lamoda, "lamoda", 5000, 4500, 3900, LocalDate.of(2027, 8, 15), "LM-5000-77781", null,
                "active", "api", ago(1, 2), false, ago(1, 3));
        listing(petr, wb, "wildberries", 1000, 1000, 900, LocalDate.of(2027, 2, 28), "WB-1000-24680", null,
                "active", "moderator", ago(9, 1), false, ago(9, 2));
        listing(maria, mvideo, "mvideo", 5000, 5000, 4400, LocalDate.of(2027, 9, 1), "MV-1209-3344-5566", "0042",
                "active", "api", ago(0, 5), false, ago(0, 6));
        listing(anastasia, sportmaster, "sportmaster", 3000, 3000, 2550, LocalDate.of(2027, 4, 1), "SM-3000-12345-0001", null,
                "active", "api", ago(1, 8), false, ago(1, 9));
        listing(petr, detmir, "detmir", 2000, 2000, 1700, LocalDate.of(2027, 3, 8), "DM-2000-5566", null,
                "active", "api", ago(2, 7), false, ago(2, 8));

        listing(petr, goldApple, "goldapple", 3000, 3000, 2600, LocalDate.of(2027, 5, 1), "GA-30000-11122", null,
                "on_check", null, null, true, ago(0, 3));
        listing(maria, hoff, "hoff", 5000, 5000, 4300, LocalDate.of(2027, 7, 1), "HF-5000-99001", null,
                "on_check", null, null, true, ago(0, 1));

        List<UUID> buyers = List.of(ivan, maria, petr);
        int[] scores = {5, 5, 5, 5, 4, 5, 5, 5, 5, 5, 5};
        for (int i = 0; i < 12; i++) {
            UUID buyer = buyers.get(i % buyers.size());
            UUID storeId = i % 3 == 0 ? mvideo : (i % 3 == 1 ? letual : sportmaster);
            String slug = i % 3 == 0 ? "mvideo" : (i % 3 == 1 ? "letual" : "sportmaster");
            long face = i % 3 == 0 ? 10000 : 5000;
            long price = Math.round(face * (0.84 + (i % 4) * 0.01) / 100.0) * 100;
            String code = i % 3 == 0 ? String.format("MV-%04d-%04d-%04d", 1000 + i, 2000 + i, 3000 + i) : "SOLD-" + slug + "-" + i;
            OffsetDateTime created = ago(80 - i * 6, 0);
            UUID l = listing(anastasia, storeId, slug, face, face, price, LocalDate.of(2027, 6, 1), code,
                    i % 3 == 0 ? "1234" : null, "sold", "api", created.plusMinutes(1), false, created);
            OffsetDateTime dealAt = created.plusHours(20 + random.nextInt(40));
            completedDeal(l, buyer, anastasia, price * 100, dealAt, card, i < scores.length ? scores[i] : 0,
                    i < scores.length ? reviewText(i) : null);
        }
        for (int i = 0; i < 4; i++) {
            long face = 3000;
            long price = 2600 + i * 50;
            OffsetDateTime created = ago(60 - i * 10, 0);
            UUID l = listing(maria, ozon, "ozon", face, face, price, LocalDate.of(2027, 6, 1), "OZ-SOLD-" + i, null,
                    "sold", "api", created.plusMinutes(1), false, created);
            completedDeal(l, i % 2 == 0 ? ivan : petr, maria, price * 100, created.plusDays(1), null, 5, null);
        }
        users.recalculateRating(anastasia);
        users.recalculateRating(maria);
        users.recalculateRating(ivan);
        users.recalculateRating(petr);

        UUID paidListing = listing(maria, detmir, "detmir", 3000, 3000, 2550, LocalDate.of(2027, 4, 15), "DM-3000-7788", null,
                "reserved", "api", ago(3, 0), false, ago(3, 1));
        UUID paidDeal = openDeal(paidListing, ivan, maria, 255000, "paid", ago(0, 2), null);
        jdbc.sql("UPDATE deals SET confirm_deadline = now() + interval '70 hours' WHERE id = :id").param("id", paidDeal).update();

        UUID disputeListing = listing(petr, ozon, "ozon", 5000, 5000, 4300, LocalDate.of(2027, 5, 5), "OZ-TWICE-5000-1", null,
                "reserved", "api", ago(5, 0), false, ago(5, 2));
        UUID disputeDeal = openDeal(disputeListing, ivan, petr, 430000, "disputed", ago(1, 6), ago(1, 5));
        jdbc.sql("UPDATE deals SET confirm_deadline = now() + interval '40 hours' WHERE id = :id").param("id", disputeDeal).update();
        UUID dispute = jdbc.sql("""
                        INSERT INTO disputes (deal_id, reason, status, seller_deadline, created_at)
                        VALUES (:d, 'redeemed', 'waiting_seller', now() + interval '44 hours', now() - interval '4 hours') RETURNING id
                        """).param("d", disputeDeal).query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO dispute_messages (dispute_id, author_id, text, created_at)
                        VALUES (:d, :a, 'На кассе Ozon написали, что сертификат уже использован', now() - interval '4 hours')
                        """).param("d", dispute).param("a", ivan).update();
        Map<String, Object> check = new HashMap<>();
        check.put("status", "redeemed");
        check.put("balance", 0);
        check.put("last_redeemed_at", ago(2, 0).toString());
        check.put("checked_at", ago(0, 4).toString());
        check.put("hint", "likely_buyer");
        check.put("hint_text", "Код списан до выдачи покупателю — вероятно, спор в пользу покупателя");
        jdbc.sql("UPDATE disputes SET store_check_result = CAST(:r AS jsonb) WHERE id = :id").param("r", Json.write(check)).param("id", dispute).update();
        audit(ivan, "dispute.opened", "dispute", dispute, Map.of("reason", "redeemed"), ago(0, 4));

        notification(anastasia, "listing.approved", "Сертификат опубликован",
                "Магазин М.Видео подтвердил остаток и срок — сертификат уже в каталоге");
        notification(ivan, "deal.paid", "Оплата прошла — код доступен",
                Money.rub(255000) + " удерживаются до проверки. У вас 72 часа, чтобы проверить код");
        notification(petr, "dispute.opened", "Покупатель открыл спор",
                "Покупатель сообщил: код уже погашен. Ответьте в течение 48 часов и приложите доказательства");
        audit(admin, "settings.changed", "settings", null, Map.of("commission_rate", Map.of("old", 0.1, "new", 0.1)), ago(30, 0));
        audit(moderator, "listing.approved", "listing", null, Map.of("method", "moderator"), ago(4, 5));
    }

    private String reviewText(int i) {
        String[] texts = {"Код сработал сразу, спасибо!", "Всё честно, быстро ответила", "Отличный продавец",
                "Сертификат приняли на кассе без вопросов", "Немного задержалась с ответом, но всё ок", "Рекомендую",
                "Быстро и надёжно", "Всё как в описании", "Спасибо, пользуюсь", "Супер, остаток совпал", "Хорошая скидка"};
        return texts[i % texts.length];
    }

    private void completedDeal(UUID listing, UUID buyer, UUID seller, long amount, OffsetDateTime createdAt, UUID card,
                               int score, String text) {
        long commission = amount / 10;
        UUID deal = jdbc.sql("""
                        INSERT INTO deals (listing_id, buyer_id, seller_id, amount, commission, status, reserved_until,
                                           code_revealed_at, confirm_deadline, completed_at, completion_type, idempotency_key, created_at)
                        VALUES (:l, :b, :s, :a, :c, 'completed', :ca, :ca, :ca, :done, 'buyer_confirmed', :k, :ca) RETURNING id
                        """)
                .param("l", listing).param("b", buyer).param("s", seller).param("a", amount).param("c", commission)
                .param("ca", createdAt).param("done", createdAt.plusHours(3)).param("k", UUID.randomUUID())
                .query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO payments (deal_id, provider_payment_id, status, amount, created_at)
                        VALUES (:d, :p, 'captured', :a, :ca)
                        """).param("d", deal).param("p", "pay_seed_" + deal).param("a", amount).param("ca", createdAt).update();
        jdbc.sql("""
                        INSERT INTO payouts (deal_id, seller_id, payout_method_id, provider_payout_id, amount, status, attempts, created_at, updated_at)
                        VALUES (:d, :s, :m, :p, :a, 'succeeded', 1, :ca, :ca)
                        """).param("d", deal).param("s", seller).param("m", card).param("p", "po_seed_" + deal)
                .param("a", amount - commission).param("ca", createdAt.plusHours(3)).update();
        if (score > 0) {
            jdbc.sql("""
                            INSERT INTO reviews (deal_id, author_id, target_id, score, text, created_at)
                            VALUES (:d, :a, :t, :s, :x, :ca)
                            """).param("d", deal).param("a", buyer).param("t", seller).param("s", score).param("x", text)
                    .param("ca", createdAt.plusHours(4)).update();
        }
    }

    private UUID openDeal(UUID listing, UUID buyer, UUID seller, long amount, String status, OffsetDateTime createdAt,
                          OffsetDateTime revealedAt) {
        UUID deal = jdbc.sql("""
                        INSERT INTO deals (listing_id, buyer_id, seller_id, amount, commission, status, reserved_until,
                                           code_revealed_at, confirm_deadline, idempotency_key, created_at)
                        VALUES (:l, :b, :s, :a, :c, CAST(:st AS deal_status), :ru, :rev, :cd, :k, :ca) RETURNING id
                        """)
                .param("l", listing).param("b", buyer).param("s", seller).param("a", amount).param("c", amount / 10)
                .param("st", status).param("ru", createdAt.plusMinutes(15)).param("rev", revealedAt)
                .param("cd", createdAt.plusHours(72)).param("k", UUID.randomUUID()).param("ca", createdAt)
                .query(UUID.class).single();
        String providerId = "pay_seed_" + deal;
        jdbc.sql("INSERT INTO payments (deal_id, provider_payment_id, status, amount) VALUES (:d, :p, 'held', :a)")
                .param("d", deal).param("p", providerId).param("a", amount).update();
        jdbc.sql("INSERT INTO psp_objects (id, kind, status, amount, data) VALUES (:id, 'payment', 'waiting_for_capture', :a, CAST(:d AS jsonb))")
                .param("id", providerId).param("a", amount)
                .param("d", Json.write(Map.of("refunded", 0, "metadata", Map.of("deal_id", deal.toString())))).update();
        audit(buyer, "deal.reserved", "deal", deal, Map.of("amount", amount), createdAt);
        audit(null, "deal.paid", "deal", deal, Map.of("amount", amount), createdAt.plusMinutes(2));
        if (revealedAt != null) {
            audit(buyer, "code.revealed", "deal", deal, Map.of("device", "iPhone 13", "ip", "95.170.12.4"), revealedAt);
        }
        return deal;
    }

    private void audit(UUID actor, String action, String type, UUID entity, Map<String, ?> details, OffsetDateTime at) {
        jdbc.sql("""
                        INSERT INTO audit_log (at, actor_id, action, entity_type, entity_id, details)
                        VALUES (:at, :a, :act, :t, :e, CAST(:d AS jsonb))
                        """)
                .param("at", at).param("a", actor).param("act", action).param("t", type).param("e", entity)
                .param("d", Json.write(details)).update();
    }

    private void notification(UUID user, String type, String title, String body) {
        jdbc.sql("INSERT INTO notifications (user_id, type, payload) VALUES (:u, :t, CAST(:p AS jsonb))")
                .param("u", user).param("t", type).param("p", Json.write(Map.of("title", title, "body", body))).update();
    }
}
