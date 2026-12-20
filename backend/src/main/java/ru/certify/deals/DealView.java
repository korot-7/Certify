package ru.certify.deals;

import ru.certify.listings.ListingViews;
import ru.certify.users.UserViews;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

public record DealView(UUID id, long number, ListingViews.ListingCard listing, String role, String status, long amount,
                       Long commission, Long payoutAmount, String payoutStatus, OffsetDateTime reservedUntil,
                       OffsetDateTime codeRevealedAt, OffsetDateTime confirmDeadline, OffsetDateTime completedAt,
                       String completionType, Map<String, Object> payment, UUID disputeId, String disputeStatus,
                       UserViews.PublicUser counterparty, boolean canReview, boolean reviewLeft,
                       OffsetDateTime createdAt) {
}
