package ru.certify.stores;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import ru.certify.common.Errors;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class StoreService {

    private final JdbcClient jdbc;

    public StoreService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<StoreRow> find(UUID id) {
        return jdbc.sql("SELECT * FROM stores WHERE id = :id").param("id", id).query(StoreRow::map).optional();
    }

    public StoreRow get(UUID id) {
        return find(id).orElseThrow(Errors::notFound);
    }

    public List<StoreRow> search(String q, String category, boolean onlyActive) {
        StringBuilder sql = new StringBuilder("SELECT * FROM stores WHERE 1 = 1");
        if (onlyActive) {
            sql.append(" AND is_active");
        }
        if (q != null && !q.isBlank()) {
            sql.append(" AND (name ILIKE :q OR slug ILIKE :q OR similarity(name, :raw) > 0.3)");
        }
        if (category != null && !category.isBlank()) {
            sql.append(" AND category = CAST(:c AS store_category)");
        }
        sql.append(" ORDER BY name");
        var spec = jdbc.sql(sql.toString());
        if (q != null && !q.isBlank()) {
            spec = spec.param("q", "%" + q.trim() + "%").param("raw", q.trim());
        }
        if (category != null && !category.isBlank()) {
            spec = spec.param("c", category);
        }
        return spec.query(StoreRow::map).list();
    }
}
