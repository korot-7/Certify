package ru.certify.deals;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.common.PageResponse;
import ru.certify.security.AuthUser;
import ru.certify.security.CurrentUser;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DealController {

    private final DealService deals;

    public DealController(DealService deals) {
        this.deals = deals;
    }

    public record CreateDealRequest(UUID listingId, String returnUrl) {
    }

    @PostMapping("/deals")
    public ResponseEntity<DealView> create(@RequestHeader("Idempotency-Key") String idempotencyKey,
                                           @RequestBody CreateDealRequest request) {
        AuthUser user = CurrentUser.get();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(deals.create(user, request.listingId(), idempotencyKey, request.returnUrl()));
    }

    @GetMapping("/deals/{id}")
    public DealView get(@PathVariable UUID id) {
        UUID userId = CurrentUser.get().id();
        return deals.view(deals.forParty(userId, id), userId);
    }

    @GetMapping("/me/deals")
    public PageResponse<DealView> mine(@RequestParam String role,
                                       @RequestParam(required = false) String status,
                                       @RequestParam(required = false) Integer limit,
                                       @RequestParam(required = false) String cursor) {
        return deals.mine(CurrentUser.get().id(), role, status, limit, cursor);
    }

    @GetMapping("/deals/{id}/code")
    public ResponseEntity<DealService.CodeView> code(@PathVariable UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(deals.code(CurrentUser.get().id(), id));
    }

    @PostMapping("/deals/{id}/confirm")
    public DealView confirm(@PathVariable UUID id,
                            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return deals.confirm(CurrentUser.get().id(), id);
    }

    public record PayRequest(String returnUrl) {
    }

    @PostMapping("/deals/{id}/pay")
    public DealView pay(@PathVariable UUID id, @RequestBody(required = false) PayRequest request) {
        return deals.retryPayment(CurrentUser.get().id(), id, request == null ? null : request.returnUrl());
    }

    @PostMapping("/deals/{id}/cancel")
    public DealView cancel(@PathVariable UUID id) {
        return deals.cancel(CurrentUser.get().id(), id);
    }
}
