package ru.certify.storage;

import org.springframework.stereotype.Service;
import ru.certify.common.Errors;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class FileKeys {

    private static final Pattern KEY = Pattern.compile("^(certificates|disputes)/[0-9a-f-]{36}/[0-9a-f-]{36}\\.(jpg|png|pdf)$");

    private final StorageService storage;

    public FileKeys(StorageService storage) {
        this.storage = storage;
    }

    public void requireOwned(UUID userId, String purpose, String key) {
        if (key == null || !KEY.matcher(key).matches() || !key.startsWith(purpose + "s/" + userId + "/")) {
            throw Errors.unprocessable("bad_file_key", "Файл не найден, загрузите его ещё раз");
        }
        if (!storage.exists(key)) {
            throw Errors.unprocessable("bad_file_key", "Файл не найден, загрузите его ещё раз");
        }
    }

    public void requireOwned(UUID userId, String purpose, List<String> keys) {
        if (keys == null) {
            return;
        }
        if (keys.size() > 5) {
            throw Errors.unprocessable("too_many_attachments", "Можно приложить не больше 5 файлов");
        }
        keys.forEach(k -> requireOwned(userId, purpose, k));
    }

    public static String toPgArray(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return "{}";
        }
        return "{" + String.join(",", keys.stream().map(k -> "\"" + k + "\"").toList()) + "}";
    }
}
