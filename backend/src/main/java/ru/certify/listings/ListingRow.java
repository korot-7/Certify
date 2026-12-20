package ru.certify.listings;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

import static ru.certify.common.Time.ts;

public record ListingRow(
        UUID id, UUID sellerId, UUID storeId, long faceValue, long balance, long price, BigDecimal commissionRate,
        LocalDate expiresOn, byte[] codeCiphertext, byte[] codeDekEnc, String fileKey, String status,
        String verificationMethod, OffsetDateTime verifiedAt, boolean manualCheck, Long apiBalance, String rejectReason,
        UUID takenBy, OffsetDateTime takenUntil, int viewsCount, OffsetDateTime createdAt, OffsetDateTime updatedAt,
        String storeName, String storeCategory, String storeLogoUrl, String storeBrandColor, boolean storeHasPin,
        String storeIntegration, String sellerName, BigDecimal sellerRating, int sellerReviews,
        OffsetDateTime sellerPhoneVerifiedAt, OffsetDateTime sellerCreatedAt, int sellerDeals,
        OffsetDateTime reservedUntil) {

    public static final String SELECT = """
            SELECT l.*, s.name AS s_name, s.category AS s_category, s.logo_url AS s_logo_url,
                   s.brand_color AS s_brand_color, s.has_pin AS s_has_pin, s.integration AS s_integration,
                   u.display_name AS u_name, u.rating_avg AS u_rating, u.rating_count AS u_reviews,
                   u.phone_verified_at AS u_phone_verified_at, u.created_at AS u_created_at,
                   (SELECT count(*) FROM deals d WHERE (d.buyer_id = u.id OR d.seller_id = u.id) AND d.status = 'completed') AS u_deals,
                   (SELECT max(d.reserved_until) FROM deals d WHERE d.listing_id = l.id AND d.status = 'reserved') AS reserved_until
            FROM listings l
            JOIN stores s ON s.id = l.store_id
            JOIN users u ON u.id = l.seller_id
            """;

    public static ListingRow map(ResultSet rs, int i) throws SQLException {
        return new ListingRow(
                rs.getObject("id", UUID.class),
                rs.getObject("seller_id", UUID.class),
                rs.getObject("store_id", UUID.class),
                rs.getLong("face_value"),
                rs.getLong("balance"),
                rs.getLong("price"),
                rs.getBigDecimal("commission_rate"),
                rs.getObject("expires_on", LocalDate.class),
                rs.getBytes("code_ciphertext"),
                rs.getBytes("code_dek_enc"),
                rs.getString("file_key"),
                rs.getString("status"),
                rs.getString("verification_method"),
                ts(rs, "verified_at"),
                rs.getBoolean("manual_check"),
                (Long) rs.getObject("api_balance"),
                rs.getString("reject_reason"),
                rs.getObject("taken_by", UUID.class),
                ts(rs, "taken_until"),
                rs.getInt("views_count"),
                ts(rs, "created_at"),
                ts(rs, "updated_at"),
                rs.getString("s_name"),
                rs.getString("s_category"),
                rs.getString("s_logo_url"),
                rs.getString("s_brand_color"),
                rs.getBoolean("s_has_pin"),
                rs.getString("s_integration"),
                rs.getString("u_name"),
                rs.getBigDecimal("u_rating"),
                rs.getInt("u_reviews"),
                ts(rs, "u_phone_verified_at"),
                ts(rs, "u_created_at"),
                rs.getInt("u_deals"),
                ts(rs, "reserved_until"));
    }
}
