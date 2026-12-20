package ru.certify.common;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

public final class Cursor {

    private Cursor() {
    }

    public static int limit(Integer limit) {
        if (limit == null) {
            return 20;
        }
        return Math.max(1, Math.min(100, limit));
    }

    public static int offset(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return 0;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (!raw.startsWith("o:")) {
                throw Errors.badRequest("bad_cursor", "Неверный курсор");
            }
            return Math.max(0, Integer.parseInt(raw.substring(2)));
        } catch (IllegalArgumentException e) {
            throw Errors.badRequest("bad_cursor", "Неверный курсор");
        }
    }

    public static String next(int offset, int limit, int fetched) {
        if (fetched <= limit) {
            return null;
        }
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(("o:" + (offset + limit)).getBytes(StandardCharsets.UTF_8));
    }

    public static <R, T> PageResponse<T> page(List<R> rows, int offset, int limit, Function<R, T> mapper) {
        List<T> items = rows.stream().limit(limit).map(mapper).toList();
        return new PageResponse<>(items, next(offset, limit, rows.size()));
    }
}
