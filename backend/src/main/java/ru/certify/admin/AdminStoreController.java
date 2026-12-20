package ru.certify.admin;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.audit.AuditService;
import ru.certify.common.Errors;
import ru.certify.common.Json;
import ru.certify.crypto.CryptoService;
import ru.certify.security.CurrentUser;
import ru.certify.stores.StoreGatewayRegistry;
import ru.certify.stores.StoreRow;
import ru.certify.stores.StoreService;
import ru.certify.stores.StoreViews;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

@RestController
@RequestMapping("/api/v1/admin/stores")
@PreAuthorize("hasRole('ADMIN')")
public class AdminStoreController {

    private static final Set<String> CATEGORIES = Set.of("electronics", "beauty", "clothes", "home", "marketplace", "sport", "kids", "other");

    private final JdbcClient jdbc;
    private final StoreService stores;
    private final StoreGatewayRegistry gateways;
    private final CryptoService crypto;
    private final AuditService audit;

    public AdminStoreController(JdbcClient jdbc, StoreService stores, StoreGatewayRegistry gateways, CryptoService crypto,
                                AuditService audit) {
        this.jdbc = jdbc;
        this.stores = stores;
        this.gateways = gateways;
        this.crypto = crypto;
        this.audit = audit;
    }

    @GetMapping
    public List<StoreViews.StoreAdmin> list() {
        return stores.search(null, null, false).stream().map(StoreViews.StoreAdmin::of).toList();
    }

    @GetMapping("/adapters")
    public List<String> adapters() {
        return gateways.adapters();
    }

    private void validate(StoreViews.StoreInput in, boolean creating) {
        if (creating && (in.name() == null || in.name().isBlank())) {
            throw Errors.unprocessable("name_required", "Укажите название");
        }
        if (creating && (in.category() == null || !CATEGORIES.contains(in.category()))) {
            throw Errors.unprocessable("bad_category", "Выберите категорию");
        }
        if (!creating && in.category() != null && !CATEGORIES.contains(in.category())) {
            throw Errors.unprocessable("bad_category", "Выберите категорию");
        }
        if (in.codePattern() != null && !in.codePattern().isBlank()) {
            try {
                Pattern.compile(in.codePattern());
            } catch (PatternSyntaxException e) {
                throw Errors.unprocessable("bad_code_pattern", "Неверное регулярное выражение формата кода");
            }
        }
        if (in.integration() != null && !in.integration().isBlank() && gateways.find(in.integration()).isEmpty()) {
            throw Errors.unprocessable("unknown_adapter", "Адаптер интеграции не найден");
        }
        if (in.brandColor() != null && !in.brandColor().isBlank() && !in.brandColor().matches("^#[0-9A-Fa-f]{6}$")) {
            throw Errors.unprocessable("bad_color", "Цвет в формате #RRGGBB");
        }
    }

    private static String slugify(String name) {
        String translit = name.toLowerCase(Locale.ROOT);
        String[][] map = {{"а", "a"}, {"б", "b"}, {"в", "v"}, {"г", "g"}, {"д", "d"}, {"е", "e"}, {"ё", "e"}, {"ж", "zh"},
                {"з", "z"}, {"и", "i"}, {"й", "y"}, {"к", "k"}, {"л", "l"}, {"м", "m"}, {"н", "n"}, {"о", "o"}, {"п", "p"},
                {"р", "r"}, {"с", "s"}, {"т", "t"}, {"у", "u"}, {"ф", "f"}, {"х", "h"}, {"ц", "c"}, {"ч", "ch"}, {"ш", "sh"},
                {"щ", "sch"}, {"ъ", ""}, {"ы", "y"}, {"ь", ""}, {"э", "e"}, {"ю", "yu"}, {"я", "ya"}};
        for (String[] pair : map) {
            translit = translit.replace(pair[0], pair[1]);
        }
        return translit.replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@RequestBody StoreViews.StoreInput in) {
        validate(in, true);
        String slug = in.slug() == null || in.slug().isBlank() ? slugify(in.name()) : in.slug().trim();
        if (jdbc.sql("SELECT count(*) FROM stores WHERE slug = :s").param("s", slug).query(Integer.class).single() > 0) {
            throw Errors.conflict("slug_taken", "Магазин с таким коротким именем уже есть");
        }
        String integration = in.integration() == null || in.integration().isBlank() ? null : in.integration();
        byte[] secret = in.integrationCredentials() == null || in.integrationCredentials().isEmpty() ? null
                : crypto.encryptSecret(Json.write(in.integrationCredentials()));
        UUID id = jdbc.sql("""
                        INSERT INTO stores (name, slug, category, logo_url, brand_color, code_pattern, has_pin, integration,
                                            integration_secret_enc, balance_check_url, is_active)
                        VALUES (:n, :slug, CAST(:c AS store_category), :logo, :color, :pattern, :pin, :int, :sec, :url, :active)
                        RETURNING id
                        """)
                .param("n", in.name().trim()).param("slug", slug).param("c", in.category()).param("logo", in.logoUrl())
                .param("color", in.brandColor()).param("pattern", blankToNull(in.codePattern()))
                .param("pin", Boolean.TRUE.equals(in.hasPin())).param("int", integration).param("sec", secret)
                .param("url", in.balanceCheckUrl()).param("active", in.isActive() == null || in.isActive())
                .query(UUID.class).single();
        Map<String, Object> test = null;
        if (integration != null) {
            test = testIntegration(id);
            if (!Boolean.TRUE.equals(test.get("ok"))) {
                jdbc.sql("UPDATE stores SET integration = NULL WHERE id = :id").param("id", id).update();
            }
        }
        audit.log(CurrentUser.get().id(), "store.created", "store", id, Map.of("name", in.name(), "integration", String.valueOf(integration)));
        Map<String, Object> result = new HashMap<>();
        result.put("store", StoreViews.StoreAdmin.of(stores.get(id)));
        result.put("integration_test", test);
        return result;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    @PatchMapping("/{id}")
    @Transactional
    public StoreViews.StoreAdmin update(@PathVariable UUID id, @RequestBody StoreViews.StoreInput in) {
        validate(in, false);
        StoreRow old = stores.get(id);
        Map<String, Object> changes = new HashMap<>();
        StringBuilder sql = new StringBuilder("UPDATE stores SET name = name");
        Map<String, Object> params = new HashMap<>();
        params.put("id", id);
        if (in.name() != null && !in.name().isBlank()) {
            sql.append(", name = :n");
            params.put("n", in.name().trim());
            changes.put("name", Map.of("old", old.name(), "new", in.name().trim()));
        }
        if (in.category() != null) {
            sql.append(", category = CAST(:c AS store_category)");
            params.put("c", in.category());
            changes.put("category", Map.of("old", old.category(), "new", in.category()));
        }
        if (in.logoUrl() != null) {
            sql.append(", logo_url = :logo");
            params.put("logo", blankToNull(in.logoUrl()));
        }
        if (in.brandColor() != null) {
            sql.append(", brand_color = :color");
            params.put("color", blankToNull(in.brandColor()));
        }
        if (in.codePattern() != null) {
            sql.append(", code_pattern = :pattern");
            params.put("pattern", blankToNull(in.codePattern()));
            changes.put("code_pattern", Map.of("old", String.valueOf(old.codePattern()), "new", in.codePattern()));
        }
        if (in.hasPin() != null) {
            sql.append(", has_pin = :pin");
            params.put("pin", in.hasPin());
            changes.put("has_pin", Map.of("old", old.hasPin(), "new", in.hasPin()));
        }
        if (in.integration() != null) {
            sql.append(", integration = :int");
            params.put("int", blankToNull(in.integration()));
            changes.put("integration", Map.of("old", String.valueOf(old.integration()), "new", in.integration()));
        }
        if (in.integrationCredentials() != null && !in.integrationCredentials().isEmpty()) {
            sql.append(", integration_secret_enc = :sec");
            params.put("sec", crypto.encryptSecret(Json.write(in.integrationCredentials())));
            changes.put("integration_credentials", "updated");
        }
        if (in.balanceCheckUrl() != null) {
            sql.append(", balance_check_url = :url");
            params.put("url", blankToNull(in.balanceCheckUrl()));
        }
        if (in.isActive() != null) {
            sql.append(", is_active = :active");
            params.put("active", in.isActive());
            changes.put("is_active", Map.of("old", old.isActive(), "new", in.isActive()));
        }
        sql.append(" WHERE id = :id");
        var spec = jdbc.sql(sql.toString());
        for (var e : params.entrySet()) {
            spec = spec.param(e.getKey(), e.getValue());
        }
        spec.update();
        audit.log(CurrentUser.get().id(), "store.updated", "store", id, changes);
        return StoreViews.StoreAdmin.of(stores.get(id));
    }

    @PostMapping("/{id}/test-integration")
    public Map<String, Object> test(@PathVariable UUID id) {
        Map<String, Object> result = testIntegration(id);
        audit.log(CurrentUser.get().id(), "store.integration_tested", "store", id, result);
        return result;
    }

    private Map<String, Object> testIntegration(UUID id) {
        StoreRow store = stores.get(id);
        long start = System.currentTimeMillis();
        Map<String, Object> result = new HashMap<>();
        if (store.integration() == null) {
            result.put("ok", false);
            result.put("latency_ms", 0);
            result.put("error", "Интеграция не выбрана");
            return result;
        }
        boolean ok = gateways.ping(store);
        result.put("ok", ok);
        result.put("latency_ms", System.currentTimeMillis() - start);
        result.put("error", ok ? null : "Магазин не ответил на тестовый запрос");
        return result;
    }
}
