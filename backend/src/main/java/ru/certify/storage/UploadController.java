package ru.certify.storage;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.certify.common.Errors;
import ru.certify.security.CurrentUser;
import ru.certify.users.UserService;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class UploadController {

    private static final long MAX_SIZE = 10L * 1024 * 1024;
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "application/pdf", "pdf");

    private final FileTokenService tokens;
    private final StorageService storage;
    private final UserService users;

    public UploadController(FileTokenService tokens, StorageService storage, UserService users) {
        this.tokens = tokens;
        this.storage = storage;
        this.users = users;
    }

    public record UploadRequest(@NotBlank String purpose, @NotBlank String contentType, @NotNull Long size) {
    }

    public record UploadResponse(String uploadUrl, String fileKey) {
    }

    @PostMapping("/uploads")
    @ResponseStatus(HttpStatus.CREATED)
    public UploadResponse create(@Valid @RequestBody UploadRequest request) {
        UUID userId = CurrentUser.get().id();
        users.requireTrader(userId);
        if (!"certificate".equals(request.purpose()) && !"dispute".equals(request.purpose())) {
            throw Errors.unprocessable("bad_purpose", "Неизвестное назначение файла");
        }
        String ext = EXTENSIONS.get(request.contentType());
        if (ext == null) {
            throw Errors.unprocessable("unsupported_file_type", "Можно загрузить только JPEG, PNG или PDF");
        }
        if (request.size() <= 0 || request.size() > MAX_SIZE) {
            throw Errors.unprocessable("file_too_large", "Файл должен быть не больше 10 МБ");
        }
        String key = request.purpose() + "s/" + userId + "/" + UUID.randomUUID() + "." + ext;
        String token = tokens.create("put", key, request.contentType(), request.size(), Duration.ofMinutes(10));
        return new UploadResponse(tokens.uploadUrl(token), key);
    }

    @PutMapping("/uploads/blob/{token}")
    public ResponseEntity<Void> upload(@PathVariable String token, @RequestBody byte[] body) {
        Map<String, Object> claims = tokens.verify(token, "put");
        String contentType = (String) claims.get("ct");
        long max = ((Number) claims.get("max")).longValue();
        if (body.length == 0 || body.length > Math.min(max, MAX_SIZE)) {
            throw Errors.unprocessable("file_too_large", "Размер файла не совпадает с заявленным");
        }
        if (!matchesMagic(contentType, body)) {
            throw Errors.unprocessable("unsupported_file_type", "Содержимое файла не совпадает с типом");
        }
        storage.put((String) claims.get("k"), body, contentType);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/files/{token}")
    public ResponseEntity<byte[]> download(@PathVariable String token) {
        Map<String, Object> claims = tokens.verify(token, "get");
        StorageService.StoredFile file = storage.get((String) claims.get("k")).orElseThrow(Errors::notFound);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(file.contentType() == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(file.contentType()))
                .body(file.bytes());
    }

    static boolean matchesMagic(String contentType, byte[] b) {
        return switch (contentType) {
            case "image/jpeg" -> b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8;
            case "image/png" -> b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            case "application/pdf" -> b.length > 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F';
            default -> false;
        };
    }
}
