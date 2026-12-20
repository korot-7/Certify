package ru.certify.listings;

import ru.certify.common.Money;
import ru.certify.stores.StoreViews;
import ru.certify.users.UserViews;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

public final class ListingViews {

    private ListingViews() {
    }

    public record Verification(String method, OffsetDateTime verifiedAt) {
    }

    public record ListingCard(UUID id, StoreViews.Store store, long faceValue, long balance, long price,
                              int discountPercent, long savings, LocalDate expiresOn, long daysToExpiry, String status,
                              Verification verification, UserViews.PublicUser seller, OffsetDateTime reservedUntil) {
    }

    public record MyListing(UUID id, StoreViews.Store store, long faceValue, long balance, long price,
                            int discountPercent, long savings, LocalDate expiresOn, long daysToExpiry, String status,
                            Verification verification, UserViews.PublicUser seller, OffsetDateTime reservedUntil,
                            double commissionRate, long commission, long payoutAmount, String rejectReason,
                            Long apiBalance, boolean manualCheck, int viewsCount, OffsetDateTime createdAt,
                            UUID takenBy, OffsetDateTime takenUntil) {
    }

    static StoreViews.Store store(ListingRow r) {
        return new StoreViews.Store(r.storeId(), r.storeName(), r.storeCategory(), r.storeLogoUrl(), r.storeBrandColor(),
                r.storeHasPin(), r.storeIntegration() != null);
    }

    static UserViews.PublicUser seller(ListingRow r) {
        return new UserViews.PublicUser(r.sellerId(), r.sellerName(), r.sellerRating(), r.sellerReviews(), r.sellerDeals(),
                r.sellerPhoneVerifiedAt() != null, r.sellerCreatedAt().atZoneSameInstant(ZoneOffset.UTC).toLocalDate());
    }

    static Verification verification(ListingRow r) {
        return r.verifiedAt() == null ? null : new Verification(r.verificationMethod(), r.verifiedAt());
    }

    public static ListingCard card(ListingRow r, ZoneId zone) {
        return new ListingCard(r.id(), store(r), r.faceValue(), r.balance(), r.price(),
                Money.discountPercent(r.balance(), r.price()), r.balance() - r.price(), r.expiresOn(),
                ChronoUnit.DAYS.between(LocalDate.now(zone), r.expiresOn()), r.status(), verification(r), seller(r),
                "reserved".equals(r.status()) ? r.reservedUntil() : null);
    }

    public static MyListing mine(ListingRow r, ZoneId zone) {
        long commission = Money.commission(r.price(), r.commissionRate());
        return new MyListing(r.id(), store(r), r.faceValue(), r.balance(), r.price(),
                Money.discountPercent(r.balance(), r.price()), r.balance() - r.price(), r.expiresOn(),
                ChronoUnit.DAYS.between(LocalDate.now(zone), r.expiresOn()), r.status(), verification(r), seller(r),
                "reserved".equals(r.status()) ? r.reservedUntil() : null, r.commissionRate().doubleValue(), commission,
                r.price() - commission, r.rejectReason(), r.apiBalance(), r.manualCheck(), r.viewsCount(), r.createdAt(),
                r.takenBy(), r.takenUntil());
    }
}
