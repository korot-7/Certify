package ru.certify.disputes;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.security.CurrentUser;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class DisputeController {

    private final DisputeService disputes;

    public DisputeController(DisputeService disputes) {
        this.disputes = disputes;
    }

    public record OpenRequest(String reason, String comment, List<String> attachmentKeys) {
    }

    public record MessageRequest(String text, List<String> attachmentKeys) {
    }

    @PostMapping("/deals/{id}/dispute")
    @ResponseStatus(HttpStatus.CREATED)
    public DisputeService.DisputeView open(@PathVariable UUID id, @RequestBody OpenRequest r) {
        return disputes.open(CurrentUser.get().id(), id, r.reason(), r.comment(), r.attachmentKeys());
    }

    @GetMapping("/disputes/{id}")
    public DisputeService.DisputeView get(@PathVariable UUID id) {
        return disputes.forViewer(CurrentUser.get(), id);
    }

    @PostMapping("/disputes/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    public DisputeService.Message message(@PathVariable UUID id, @RequestBody MessageRequest r) {
        return disputes.addMessage(CurrentUser.get(), id, r.text(), r.attachmentKeys());
    }
}
