package ru.certify.stores;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;

public record StoreCheck(String status, Long balance, LocalDate expiresOn, OffsetDateTime lastRedeemedAt,
                         OffsetDateTime checkedAt, String error) {

    public static StoreCheck error(String message) {
        return new StoreCheck("error", null, null, null, OffsetDateTime.now(), message);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new HashMap<>();
        map.put("status", status);
        map.put("balance", balance);
        map.put("expires_on", expiresOn == null ? null : expiresOn.toString());
        map.put("last_redeemed_at", lastRedeemedAt == null ? null : lastRedeemedAt.toString());
        map.put("checked_at", checkedAt == null ? null : checkedAt.toString());
        map.put("error", error);
        return map;
    }
}
