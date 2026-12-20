package ru.certify.users;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public final class UserViews {

    private UserViews() {
    }

    public record PublicUser(UUID id, String displayName, BigDecimal rating, int reviewsCount, int dealsCount,
                             boolean phoneVerified, LocalDate memberSince) {
    }

    public record Me(UUID id, String email, String phone, boolean phoneVerified, String displayName, String role,
                     String status, BigDecimal rating, int reviewsCount, int dealsCount, boolean notifyPush,
                     boolean notifyEmail, String referralCode, int commissionDiscounts, Integer unreadNotifications,
                     String payoutCardMask) {
    }
}
