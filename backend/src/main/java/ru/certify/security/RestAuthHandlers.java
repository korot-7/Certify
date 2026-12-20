package ru.certify.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import ru.certify.common.GlobalExceptionHandler;
import ru.certify.common.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

public final class RestAuthHandlers {

    private RestAuthHandlers() {
    }

    public static AuthenticationEntryPoint entryPoint() {
        return (request, response, ex) -> write(response, 401, "unauthorized", "Нужно войти в аккаунт");
    }

    public static AccessDeniedHandler deniedHandler() {
        return (request, response, ex) -> write(response, 403, "forbidden", "Недостаточно прав");
    }

    private static void write(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.getWriter().write(Json.write(GlobalExceptionHandler.body(code, message, null)));
    }
}
