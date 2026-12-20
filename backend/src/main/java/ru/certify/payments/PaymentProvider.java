package ru.certify.payments;

import java.util.Map;
import java.util.Optional;

public interface PaymentProvider {

    record ProviderPayment(String id, String status, long amount, long refunded, String confirmationUrl,
                           Map<String, Object> metadata) {
    }

    record ProviderPayout(String id, String status, long amount, Map<String, Object> metadata) {
    }

    record ProviderRefund(String id, String paymentId, String status, long amount) {
    }

    ProviderPayment createPayment(long amount, String description, String returnUrl, Map<String, Object> metadata);

    Optional<ProviderPayment> getPayment(String id);

    ProviderPayment capture(String id);

    ProviderPayment cancel(String id);

    ProviderRefund refund(String paymentId, long amount);

    Optional<ProviderRefund> getRefund(String id);

    ProviderPayout createPayout(long amount, String cardToken, Map<String, Object> metadata);

    Optional<ProviderPayout> getPayout(String id);

    Optional<String> cardMask(String cardToken);
}
