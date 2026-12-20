package ru.certify.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "certify")
public record AppProperties(
        String publicSiteUrl,
        String internalBaseUrl,
        String zone,
        String mailFrom,
        List<String> corsOrigins,
        boolean seedDemoData,
        boolean devTools,
        boolean staffTotpRequired,
        Jwt jwt,
        Crypto crypto,
        Storage storage,
        Payments payments
) {
    public record Jwt(String keyFile, long accessTtlSeconds, long refreshTtlDays) {
    }

    public record Crypto(String masterKey, String hmacKey) {
    }

    public record Storage(String endpoint, String region, String bucket, String accessKey, String secretKey) {
    }

    public record Payments(List<String> webhookAllowedIps) {
    }
}
