package ru.certify.listings;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class PriceHintService {

    private final JdbcClient jdbc;

    public PriceHintService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record PriceHint(Double medianDiscountPercent, int salesCount, Double medianDaysToSell) {
    }

    public PriceHint hint(UUID storeId) {
        return jdbc.sql("""
                        SELECT percentile_cont(0.5) WITHIN GROUP (ORDER BY (l.balance - d.amount) * 100.0 / l.balance) AS disc,
                               count(*) AS cnt,
                               percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM (d.created_at - l.created_at)) / 86400.0) AS days
                        FROM deals d JOIN listings l ON l.id = d.listing_id
                        WHERE l.store_id = :s AND d.status = 'completed' AND d.completed_at > now() - interval '90 days'
                        """)
                .param("s", storeId)
                .query((rs, i) -> {
                    int count = rs.getInt("cnt");
                    if (count == 0) {
                        return new PriceHint(null, 0, null);
                    }
                    return new PriceHint(Math.round(rs.getDouble("disc") * 10) / 10.0, count,
                            Math.round(rs.getDouble("days") * 10) / 10.0);
                }).single();
    }
}
