package ru.certify.stores;

import java.util.Map;
import java.util.UUID;

public final class StoreViews {

    private StoreViews() {
    }

    public record Store(UUID id, String name, String category, String logoUrl, String brandColor, boolean hasPin,
                        boolean autoVerification) {
        public static Store of(StoreRow s) {
            return new Store(s.id(), s.name(), s.category(), s.logoUrl(), s.brandColor(), s.hasPin(), s.integration() != null);
        }
    }

    public record StoreAdmin(UUID id, String name, String slug, String category, String logoUrl, String brandColor,
                             boolean hasPin, boolean autoVerification, String codePattern, String integration,
                             boolean hasCredentials, String balanceCheckUrl, boolean isActive) {
        public static StoreAdmin of(StoreRow s) {
            return new StoreAdmin(s.id(), s.name(), s.slug(), s.category(), s.logoUrl(), s.brandColor(), s.hasPin(),
                    s.integration() != null, s.codePattern(), s.integration(), s.integrationSecretEnc() != null,
                    s.balanceCheckUrl(), s.isActive());
        }
    }

    public record StoreInput(String name, String slug, String category, String logoUrl, String brandColor,
                             Boolean hasPin, String codePattern, String integration,
                             Map<String, Object> integrationCredentials, String balanceCheckUrl, Boolean isActive) {
    }
}
