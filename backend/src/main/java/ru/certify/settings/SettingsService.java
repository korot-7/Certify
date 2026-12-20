package ru.certify.settings;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import ru.certify.common.Json;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class SettingsService {

    private final JdbcClient jdbc;
    private final Map<String, JsonNode> cache = new ConcurrentHashMap<>();
    private volatile long loadedAt;

    public SettingsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    private JsonNode get(String key) {
        if (System.currentTimeMillis() - loadedAt > 10_000 || cache.isEmpty()) {
            reload();
        }
        return cache.get(key);
    }

    public synchronized void reload() {
        Map<String, JsonNode> fresh = new LinkedHashMap<>();
        jdbc.sql("SELECT key, value::text AS value FROM settings").query((rs, i) -> {
            try {
                fresh.put(rs.getString("key"), Json.mapper().readTree(rs.getString("value")));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return null;
        }).list();
        cache.clear();
        cache.putAll(fresh);
        loadedAt = System.currentTimeMillis();
    }

    public BigDecimal commissionRate() {
        return get("commission_rate").decimalValue();
    }

    public BigDecimal referralCommissionRate() {
        JsonNode node = get("referral_commission_rate");
        return node == null ? new BigDecimal("0.05") : node.decimalValue();
    }

    public int reservationMinutes() {
        return get("reservation_minutes").asInt();
    }

    public int confirmWindowHours() {
        return get("confirm_window_hours").asInt();
    }

    public int sellerDisputeAnswerHours() {
        return get("seller_dispute_answer_hours").asInt();
    }

    public long faceValueMin() {
        return get("face_value_min").asLong();
    }

    public long faceValueMax() {
        return get("face_value_max").asLong();
    }

    public BigDecimal priceMinShare() {
        return get("price_min_share").decimalValue();
    }

    public int minDaysToExpiry() {
        return get("min_days_to_expiry").asInt();
    }

    public int dailyPurchaseLimit() {
        return get("daily_purchase_limit").asInt();
    }

    public List<Integer> expiryReminderDays() {
        List<Integer> days = new ArrayList<>();
        get("expiry_reminder_days").forEach(n -> days.add(n.asInt()));
        return days;
    }

    public Map<String, Object> all() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("commission_rate", commissionRate());
        map.put("referral_commission_rate", referralCommissionRate());
        map.put("reservation_minutes", reservationMinutes());
        map.put("confirm_window_hours", confirmWindowHours());
        map.put("seller_dispute_answer_hours", sellerDisputeAnswerHours());
        map.put("face_value_min", faceValueMin());
        map.put("face_value_max", faceValueMax());
        map.put("price_min_share", priceMinShare());
        map.put("min_days_to_expiry", minDaysToExpiry());
        map.put("daily_purchase_limit", dailyPurchaseLimit());
        map.put("expiry_reminder_days", expiryReminderDays());
        return map;
    }

    public void put(String key, Object value, UUID updatedBy) {
        jdbc.sql("""
                        INSERT INTO settings (key, value, updated_by, updated_at) VALUES (:key, CAST(:value AS jsonb), :by, now())
                        ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_by = EXCLUDED.updated_by, updated_at = now()
                        """)
                .param("key", key)
                .param("value", Json.write(value))
                .param("by", updatedBy)
                .update();
        reload();
    }
}
