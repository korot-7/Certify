package ru.certify.stores;

import org.springframework.stereotype.Service;
import ru.certify.crypto.CryptoService;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Service
public class StoreGatewayRegistry {

    private final List<StoreGateway> gateways;
    private final CryptoService crypto;

    public StoreGatewayRegistry(List<StoreGateway> gateways, CryptoService crypto) {
        this.gateways = gateways;
        this.crypto = crypto;
    }

    public List<String> adapters() {
        return gateways.stream().map(StoreGateway::adapter).toList();
    }

    public Optional<StoreGateway> find(String adapter) {
        if (adapter == null) {
            return Optional.empty();
        }
        return gateways.stream().filter(g -> g.adapter().equals(adapter)).findFirst();
    }

    private String credentials(StoreRow store) {
        return store.integrationSecretEnc() == null ? null : crypto.decryptSecret(store.integrationSecretEnc());
    }

    public StoreCheck check(StoreRow store, String code, String pin, long balance, LocalDate expiry) {
        StoreGateway gateway = find(store.integration()).orElse(null);
        if (gateway == null) {
            return StoreCheck.error("no_integration");
        }
        try {
            return CompletableFuture.supplyAsync(() -> gateway.check(code, pin, balance, expiry, credentials(store)))
                    .get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            return StoreCheck.error("timeout");
        }
    }

    public StoreCheck recheck(StoreRow store, String code, long balance, LocalDate expiry, OffsetDateTime revealedAt) {
        StoreGateway gateway = find(store.integration()).orElse(null);
        if (gateway instanceof DemoStoreGateway demo) {
            return demo.recheck(code, balance, expiry, revealedAt);
        }
        if (gateway == null) {
            return StoreCheck.error("no_integration");
        }
        return check(store, code, null, balance, expiry);
    }

    public boolean ping(StoreRow store) {
        return find(store.integration()).map(g -> g.ping(credentials(store))).orElse(false);
    }
}
