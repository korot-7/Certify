package ru.certify.users;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

import static ru.certify.common.Time.ts;

public record UserRow(
        UUID id,
        String email,
        OffsetDateTime emailVerifiedAt,
        String phone,
        OffsetDateTime phoneVerifiedAt,
        String passwordHash,
        String displayName,
        String role,
        String status,
        OffsetDateTime blockedUntil,
        String blockReason,
        byte[] totpSecretEnc,
        BigDecimal ratingAvg,
        int ratingCount,
        int disputesLost,
        boolean listingsHidden,
        int commissionDiscounts,
        boolean notifyPush,
        boolean notifyEmail,
        String referralCode,
        UUID referredBy,
        OffsetDateTime createdAt
) {

    public static UserRow map(ResultSet rs, int i) throws SQLException {
        return new UserRow(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                ts(rs, "email_verified_at"),
                rs.getString("phone"),
                ts(rs, "phone_verified_at"),
                rs.getString("password_hash"),
                rs.getString("display_name"),
                rs.getString("role"),
                rs.getString("status"),
                ts(rs, "blocked_until"),
                rs.getString("block_reason"),
                rs.getBytes("totp_secret_enc"),
                rs.getBigDecimal("rating_avg"),
                rs.getInt("rating_count"),
                rs.getInt("disputes_lost"),
                rs.getBoolean("listings_hidden"),
                rs.getInt("commission_discounts"),
                rs.getBoolean("notify_push"),
                rs.getBoolean("notify_email"),
                rs.getString("referral_code"),
                rs.getObject("referred_by", UUID.class),
                ts(rs, "created_at"));
    }

    public boolean phoneVerified() {
        return phoneVerifiedAt != null;
    }

    public boolean isBlocked() {
        return "blocked".equals(status) && (blockedUntil == null || blockedUntil.isAfter(OffsetDateTime.now()));
    }

    public boolean isStaff() {
        return "moderator".equals(role) || "admin".equals(role);
    }
}
