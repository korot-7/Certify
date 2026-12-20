package ru.certify.auth;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.certify.audit.AuditService;
import ru.certify.common.Errors;
import ru.certify.config.AppProperties;
import ru.certify.crypto.CryptoService;
import ru.certify.notify.MailService;
import ru.certify.notify.SmsGateway;
import ru.certify.users.UserRow;
import ru.certify.users.UserService;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AuthService {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final Pattern PHONE = Pattern.compile("^\\+[1-9]\\d{9,14}$");
    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "12345678", "123456789", "1234567890", "password", "password1", "qwertyui", "qwerty123", "11111111",
            "00000000", "iloveyou", "1q2w3e4r", "qwertyuiop", "abc12345", "password123", "admin123", "йцукенгш");
    private static final String SUPPORT = "support@certify.ru";

    private final JdbcClient jdbc;
    private final UserService users;
    private final PasswordEncoder encoder;
    private final OneTimeCodeService codes;
    private final RateLimiter limiter;
    private final SessionService sessions;
    private final MailService mail;
    private final SmsGateway sms;
    private final AuditService audit;
    private final TotpService totp;
    private final CryptoService crypto;
    private final AppProperties props;
    private final SecureRandom random = new SecureRandom();

    public AuthService(JdbcClient jdbc, UserService users, PasswordEncoder encoder, OneTimeCodeService codes,
                       RateLimiter limiter, SessionService sessions, MailService mail, SmsGateway sms,
                       AuditService audit, TotpService totp, CryptoService crypto, AppProperties props) {
        this.jdbc = jdbc;
        this.users = users;
        this.encoder = encoder;
        this.codes = codes;
        this.limiter = limiter;
        this.sessions = sessions;
        this.mail = mail;
        this.sms = sms;
        this.audit = audit;
        this.totp = totp;
        this.crypto = crypto;
        this.props = props;
    }

    public static String normalizeEmail(String email) {
        String value = email == null ? "" : email.trim().toLowerCase();
        if (!EMAIL.matcher(value).matches() || value.length() > 254) {
            throw Errors.unprocessable("invalid_email", "Введите корректный e-mail");
        }
        return value;
    }

    public static String normalizePhone(String phone) {
        String value = phone == null ? "" : phone.replaceAll("[\\s()\\-]", "");
        if (value.matches("^8\\d{10}$")) {
            value = "+7" + value.substring(1);
        } else if (value.matches("^7\\d{10}$")) {
            value = "+" + value;
        }
        if (!PHONE.matcher(value).matches()) {
            throw Errors.unprocessable("invalid_phone", "Введите номер в формате +7 913 123-45-67");
        }
        return value;
    }

    private void checkPassword(String password) {
        if (password == null || password.length() < 8) {
            throw Errors.unprocessable("weak_password", "Пароль должен быть не короче 8 символов");
        }
        if (password.length() > 128) {
            throw Errors.unprocessable("weak_password", "Пароль слишком длинный");
        }
        if (COMMON_PASSWORDS.contains(password.toLowerCase())) {
            throw Errors.unprocessable("weak_password", "Этот пароль слишком распространён, придумайте другой");
        }
    }

    public record RegisterResult(UUID userId, int codeExpiresInSec) {
    }

    @Transactional
    public RegisterResult register(String rawEmail, String password, boolean acceptTerms, String referralCode) {
        String email = normalizeEmail(rawEmail);
        if (!acceptTerms) {
            throw Errors.unprocessable("terms_not_accepted", "Нужно принять оферту и политику обработки персональных данных");
        }
        checkPassword(password);
        Optional<UserRow> existing = users.findByEmail(email);
        UUID userId;
        if (existing.isPresent()) {
            if (existing.get().emailVerifiedAt() != null) {
                throw Errors.conflict("email_taken", "Этот e-mail уже зарегистрирован. Войдите или восстановите пароль");
            }
            userId = existing.get().id();
            jdbc.sql("UPDATE users SET password_hash = :p WHERE id = :id").param("p", encoder.encode(password)).param("id", userId).update();
        } else {
            UUID inviter = null;
            if (referralCode != null && !referralCode.isBlank()) {
                inviter = jdbc.sql("SELECT id FROM users WHERE referral_code = :c").param("c", referralCode.trim().toUpperCase())
                        .query(UUID.class).optional().orElse(null);
            }
            String name = email.substring(0, email.indexOf('@'));
            if (name.length() > 50) {
                name = name.substring(0, 50);
            }
            userId = jdbc.sql("""
                            INSERT INTO users (email, password_hash, display_name, referral_code, referred_by)
                            VALUES (:e, :p, :n, :r, :inv) RETURNING id
                            """)
                    .param("e", email).param("p", encoder.encode(password)).param("n", name)
                    .param("r", newReferralCode()).param("inv", inviter)
                    .query(UUID.class).single();
            if (inviter != null) {
                jdbc.sql("INSERT INTO referrals (inviter_id, invitee_id) VALUES (:i, :u)").param("i", inviter).param("u", userId).update();
            }
            audit.log(userId, "user.registered", "user", userId, Map.of("referred", inviter != null));
        }
        if (codes.cooldownLeft("email", email) == 0) {
            sendEmailCode(email);
        }
        return new RegisterResult(userId, 600);
    }

    private void sendEmailCode(String email) {
        String code = codes.issue("email", email, 6, Duration.ofMinutes(10), Duration.ofSeconds(60));
        mail.send(email, "Certify: код подтверждения " + code,
                "Ваш код подтверждения e-mail: " + code + "\nКод действует 10 минут.");
    }

    public void resendEmailCode(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        Optional<UserRow> user = users.findByEmail(email);
        if (user.isPresent() && user.get().emailVerifiedAt() == null) {
            sendEmailCode(email);
        }
    }

    public String newReferralCode() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        while (true) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6; i++) {
                sb.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            String code = sb.toString();
            boolean taken = jdbc.sql("SELECT count(*) FROM users WHERE referral_code = :c").param("c", code).query(Integer.class).single() > 0;
            if (!taken) {
                return code;
            }
        }
    }

    @Transactional
    public SessionService.Tokens verifyEmail(String rawEmail, String code, String deviceName) {
        String email = normalizeEmail(rawEmail);
        UserRow user = users.findByEmail(email).orElseThrow(() -> Errors.badRequest("code_expired", "Код истёк или не запрашивался"));
        codes.verify("email", email, code);
        if (user.emailVerifiedAt() == null) {
            jdbc.sql("UPDATE users SET email_verified_at = now() WHERE id = :id").param("id", user.id()).update();
            audit.log(user.id(), "email.verified", "user", user.id(), Map.of());
        }
        return sessions.create(users.get(user.id()), deviceName);
    }

    public SessionService.Tokens login(String rawEmail, String password, String deviceName, String totpCode) {
        String email = normalizeEmail(rawEmail);
        String lockKey = "login_fail:" + email;
        if (limiter.count(lockKey) >= 5) {
            throw Errors.tooMany("login_locked", "Слишком много неудачных попыток. Вход заблокирован на 15 минут",
                    Map.of("retry_after_sec", limiter.ttl(lockKey)));
        }
        Optional<UserRow> found = users.findByEmail(email);
        if (found.isEmpty() || !encoder.matches(password == null ? "" : password, found.get().passwordHash())) {
            long fails = limiter.hit(lockKey, Duration.ofMinutes(15));
            if (fails >= 5 && found.isPresent()) {
                mail.send(email, "Certify: вход заблокирован на 15 минут",
                        "Кто-то 5 раз подряд ввёл неверный пароль к вашему аккаунту. Если это были не вы — смените пароль.");
                audit.log(found.get().id(), "auth.locked", "user", found.get().id(), Map.of());
            }
            throw Errors.unauthorized("invalid_credentials", "Неверный e-mail или пароль");
        }
        UserRow user = found.get();
        users.autoUnblockIfExpired(user);
        user = users.get(user.id());
        if (user.isBlocked()) {
            Map<String, Object> details = new HashMap<>();
            details.put("reason", user.blockReason());
            details.put("blocked_until", user.blockedUntil());
            details.put("support", SUPPORT);
            throw Errors.forbidden("account_blocked", "Аккаунт заблокирован: "
                    + Optional.ofNullable(user.blockReason()).orElse("нарушение правил") + ". Поддержка: " + SUPPORT, details);
        }
        if (user.emailVerifiedAt() == null) {
            if (codes.cooldownLeft("email", email) == 0) {
                sendEmailCode(email);
            }
            throw Errors.forbidden("email_not_verified", "Подтвердите e-mail: мы отправили код на " + email);
        }
        if (user.isStaff() && props.staffTotpRequired()) {
            if (user.totpSecretEnc() == null) {
                throw Errors.forbidden("totp_not_configured", "Для сотрудника не настроен TOTP — обратитесь к администратору");
            }
            if (totpCode == null || totpCode.isBlank()) {
                throw Errors.unauthorized("totp_required", "Введите код из приложения-аутентификатора");
            }
            if (!totp.verify(crypto.decryptSecret(user.totpSecretEnc()), totpCode.trim())) {
                limiter.hit(lockKey, Duration.ofMinutes(15));
                throw Errors.unauthorized("invalid_totp", "Неверный код аутентификатора");
            }
        }
        limiter.reset(lockKey);
        audit.log(user.id(), "auth.login", "user", user.id(), Map.of());
        return sessions.create(user, deviceName);
    }

    public void forgotPassword(String rawEmail) {
        String email = normalizeEmail(rawEmail);
        users.findByEmail(email).ifPresent(u -> {
            if (codes.cooldownLeft("reset", email) > 0) {
                return;
            }
            String code = codes.issue("reset", email, 6, Duration.ofMinutes(10), Duration.ofSeconds(60));
            mail.send(email, "Certify: код для сброса пароля " + code,
                    "Код для сброса пароля: " + code + "\nКод действует 10 минут. Если вы не запрашивали сброс — проигнорируйте письмо.");
        });
    }

    @Transactional
    public void resetPassword(String rawEmail, String code, String newPassword) {
        String email = normalizeEmail(rawEmail);
        checkPassword(newPassword);
        UserRow user = users.findByEmail(email).orElseThrow(() -> Errors.badRequest("code_expired", "Код истёк или не запрашивался"));
        codes.verify("reset", email, code);
        jdbc.sql("UPDATE users SET password_hash = :p, email_verified_at = coalesce(email_verified_at, now()) WHERE id = :id")
                .param("p", encoder.encode(newPassword)).param("id", user.id()).update();
        sessions.revokeAll(user.id());
        limiter.reset("login_fail:" + email);
        audit.log(user.id(), "auth.password_reset", "user", user.id(), Map.of());
    }

    public int sendPhoneCode(UUID userId, String rawPhone) {
        String phone = normalizePhone(rawPhone);
        UserRow user = users.get(userId);
        boolean taken = jdbc.sql("SELECT count(*) FROM users WHERE phone = :p AND id <> :u")
                .param("p", phone).param("u", userId).query(Integer.class).single() > 0;
        if (taken) {
            throw Errors.conflict("phone_taken", "Этот номер уже привязан к другому аккаунту. Обратитесь в поддержку: " + SUPPORT);
        }
        String hourKey = "sms_hour:" + userId;
        if (limiter.count(hourKey) >= 3) {
            throw Errors.tooMany("sms_limit", "Не больше 3 SMS в час. Попробуйте позже",
                    Map.of("retry_after_sec", limiter.ttl(hourKey)));
        }
        String code = codes.issue("phone", userId + ":" + phone, 4, Duration.ofMinutes(5), Duration.ofSeconds(60));
        limiter.hit(hourKey, Duration.ofHours(1));
        sms.send(phone, "Certify: код подтверждения " + code + ". Никому не сообщайте его.");
        audit.log(user.id(), "phone.code_sent", "user", user.id(), Map.of("phone", phone));
        return 60;
    }

    @Transactional
    public SessionService.Tokens verifyPhone(UUID userId, UUID sessionId, String rawPhone, String code) {
        String phone = normalizePhone(rawPhone);
        codes.verify("phone", userId + ":" + phone, code);
        try {
            jdbc.sql("UPDATE users SET phone = :p, phone_verified_at = now() WHERE id = :u").param("p", phone).param("u", userId).update();
        } catch (DuplicateKeyException e) {
            throw Errors.conflict("phone_taken", "Этот номер уже привязан к другому аккаунту. Обратитесь в поддержку: " + SUPPORT);
        }
        audit.log(userId, "phone.verified", "user", userId, Map.of("phone", phone));
        return sessions.reissue(userId, sessionId);
    }
}
