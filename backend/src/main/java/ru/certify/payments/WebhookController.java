package ru.certify.payments;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.common.Errors;
import ru.certify.config.AppProperties;
import ru.certify.deals.DealService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/webhooks")
public class WebhookController {

    private static final Logger log = LoggerFactory.getLogger(WebhookController.class);

    private final List<IpAddressMatcher> allowed;
    private final DealService deals;
    private final PayoutService payouts;

    public WebhookController(AppProperties props, DealService deals, PayoutService payouts) {
        this.allowed = props.payments().webhookAllowedIps().stream().map(String::trim).map(IpAddressMatcher::new).toList();
        this.deals = deals;
        this.payouts = payouts;
    }

    @PostMapping("/yookassa")
    public ResponseEntity<Void> yookassa(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String ip = request.getRemoteAddr();
        if (allowed.stream().noneMatch(m -> m.matches(ip))) {
            log.warn("Webhook rejected from {}", ip);
            throw Errors.forbidden("ip_not_allowed", "Источник уведомления не разрешён");
        }
        String event = String.valueOf(body.get("event"));
        Object raw = body.get("object");
        if (!(raw instanceof Map<?, ?> object) || object.get("id") == null) {
            throw Errors.badRequest("bad_webhook", "Нет объекта события");
        }
        String id = object.get("id").toString();
        log.info("Webhook {} {}", event, id);
        switch (event) {
            case "payment.waiting_for_capture", "payment.succeeded" -> deals.onPaymentHeld(id);
            case "payment.canceled" -> deals.onPaymentCanceled(id);
            case "payout.succeeded" -> payouts.onProviderEvent(id, "succeeded");
            case "payout.canceled" -> payouts.onProviderEvent(id, "canceled");
            case "refund.succeeded" -> deals.onRefundSucceeded(id);
            default -> log.info("Ignored webhook event {}", event);
        }
        return ResponseEntity.ok().build();
    }
}
