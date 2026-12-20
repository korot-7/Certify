package ru.certify.stores;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

@Component
public class DemoStoreGateway implements StoreGateway {

    @Override
    public String adapter() {
        return "demo_v1";
    }

    @Override
    public StoreCheck check(String code, String pin, long declaredBalance, LocalDate declaredExpiry, String credentials) {
        String c = code == null ? "" : code.toUpperCase();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (c.contains("SLOW")) {
            try {
                Thread.sleep(12_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return StoreCheck.error("timeout");
        }
        if (c.contains("DOWN")) {
            return StoreCheck.error("store_api_unavailable");
        }
        if (c.contains("USED")) {
            return new StoreCheck("redeemed", 0L, declaredExpiry, now.minusDays(2), now, null);
        }
        if (c.contains("NONE")) {
            return new StoreCheck("not_found", null, null, null, now, null);
        }
        if (c.contains("LOW")) {
            long lower = Math.max(100, (declaredBalance * 8 / 10) / 100 * 100);
            return new StoreCheck("valid", lower, declaredExpiry, null, now, null);
        }
        return new StoreCheck("valid", declaredBalance, declaredExpiry, null, now, null);
    }

    public StoreCheck recheck(String code, long declaredBalance, LocalDate expiry, OffsetDateTime revealedAt) {
        String c = code == null ? "" : code.toUpperCase();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        OffsetDateTime reference = revealedAt == null ? now : revealedAt;
        if (c.contains("USED") || c.contains("TWICE")) {
            return new StoreCheck("redeemed", 0L, expiry, reference.minusHours(3), now, null);
        }
        if (c.contains("HALF")) {
            return new StoreCheck("valid", declaredBalance / 2, expiry, reference.minusHours(5), now, null);
        }
        if (c.contains("NONE")) {
            return new StoreCheck("not_found", null, null, null, now, null);
        }
        return new StoreCheck("redeemed", 0L, expiry, reference.plusMinutes(20), now, null);
    }

    @Override
    public boolean ping(String credentials) {
        return true;
    }
}
