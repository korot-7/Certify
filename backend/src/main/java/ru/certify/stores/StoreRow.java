package ru.certify.stores;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

public record StoreRow(UUID id, String name, String slug, String category, String logoUrl, String brandColor,
                       String codePattern, boolean hasPin, String integration, byte[] integrationSecretEnc,
                       String balanceCheckUrl, boolean isActive) {

    public static StoreRow map(ResultSet rs, int i) throws SQLException {
        return new StoreRow(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("slug"),
                rs.getString("category"), rs.getString("logo_url"), rs.getString("brand_color"),
                rs.getString("code_pattern"), rs.getBoolean("has_pin"), rs.getString("integration"),
                rs.getBytes("integration_secret_enc"), rs.getString("balance_check_url"), rs.getBoolean("is_active"));
    }
}
