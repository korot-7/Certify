package ru.certify.admin;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.common.PageResponse;
import ru.certify.disputes.DisputeService;
import ru.certify.security.CurrentUser;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/disputes")
@PreAuthorize("hasRole('MODERATOR')")
public class AdminDisputeController {

    private final DisputeService disputes;

    public AdminDisputeController(DisputeService disputes) {
        this.disputes = disputes;
    }

    public record ResolveRequest(String resolution, Long refundAmount, String text) {
    }

    @GetMapping
    public PageResponse<Map<String, Object>> list(@RequestParam(required = false) String status,
                                                  @RequestParam(required = false) Integer limit,
                                                  @RequestParam(required = false) String cursor) {
        return disputes.adminList(status, limit, cursor);
    }

    @GetMapping("/{id}")
    public Map<String, Object> detail(@PathVariable UUID id) {
        return disputes.adminDetail(CurrentUser.get(), id);
    }

    @PostMapping("/{id}/recheck")
    public Map<String, Object> recheck(@PathVariable UUID id) {
        return disputes.adminRecheck(CurrentUser.get(), id);
    }

    @PostMapping("/{id}/resolve")
    public DisputeService.ResolveResult resolve(@PathVariable UUID id,
                                                @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                @RequestBody ResolveRequest r) {
        return disputes.resolve(CurrentUser.get(), id, r.resolution(), r.refundAmount(), r.text());
    }
}
