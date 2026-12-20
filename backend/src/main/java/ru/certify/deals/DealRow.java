package ru.certify.deals;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.UUID;

import static ru.certify.common.Time.ts;

public record DealRow(UUID id, long number, UUID listingId, UUID buyerId, UUID sellerId, long amount, long commission,
                      String status, OffsetDateTime reservedUntil, OffsetDateTime codeRevealedAt,
                      OffsetDateTime confirmDeadline, OffsetDateTime completedAt, String completionType,
                      UUID idempotencyKey, OffsetDateTime createdAt, UUID disputeId, String disputeStatus) {

    public static final String SELECT = """
            SELECT d.*, ds.id AS dispute_id, ds.status::text AS dispute_status
            FROM deals d LEFT JOIN disputes ds ON ds.deal_id = d.id
            """;

    public static DealRow map(ResultSet rs, int i) throws SQLException {
        return new DealRow(rs.getObject("id", UUID.class), rs.getLong("number"), rs.getObject("listing_id", UUID.class),
                rs.getObject("buyer_id", UUID.class), rs.getObject("seller_id", UUID.class), rs.getLong("amount"),
                rs.getLong("commission"), rs.getString("status"), ts(rs, "reserved_until"), ts(rs, "code_revealed_at"),
                ts(rs, "confirm_deadline"), ts(rs, "completed_at"), rs.getString("completion_type"),
                rs.getObject("idempotency_key", UUID.class), ts(rs, "created_at"), rs.getObject("dispute_id", UUID.class),
                rs.getString("dispute_status"));
    }

    public String roleOf(UUID userId) {
        if (buyerId.equals(userId)) {
            return "buyer";
        }
        if (sellerId.equals(userId)) {
            return "seller";
        }
        return null;
    }
}
