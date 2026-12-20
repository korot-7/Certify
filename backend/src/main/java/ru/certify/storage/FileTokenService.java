package ru.certify.storage;

import org.springframework.stereotype.Service;
import ru.certify.common.Errors;
import ru.certify.common.Json;
import ru.certify.common.RequestInfo;
import ru.certify.config.AppProperties;
import ru.certify.crypto.CryptoService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

@Service
public class FileTokenService {

    private final CryptoService crypto;
    private final AppProperties props;

    public FileTokenService(CryptoService crypto, AppProperties props) {
        this.crypto = crypto;
        this.props = props;
    }

    public String create(String op, String key, String contentType, long maxSize, Duration ttl) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("op", op);
        claims.put("k", key);
        claims.put("ct", contentType);
        claims.put("max", maxSize);
        claims.put("exp", System.currentTimeMillis() + ttl.toMillis());
        String body = Base64.getUrlEncoder().withoutPadding().encodeToString(Json.write(claims).getBytes(StandardCharsets.UTF_8));
        String sig = Base64.getUrlEncoder().withoutPadding().encodeToString(crypto.hmac(("file:" + body).getBytes(StandardCharsets.UTF_8)));
        return body + "." + sig;
    }

    public Map<String, Object> verify(String token, String op) {
        int dot = token.indexOf('.');
        if (dot < 0) {
            throw Errors.forbidden("bad_file_token", "Ссылка недействительна");
        }
        String body = token.substring(0, dot);
        byte[] expected = crypto.hmac(("file:" + body).getBytes(StandardCharsets.UTF_8));
        byte[] actual;
        try {
            actual = Base64.getUrlDecoder().decode(token.substring(dot + 1));
        } catch (IllegalArgumentException e) {
            throw Errors.forbidden("bad_file_token", "Ссылка недействительна");
        }
        if (!MessageDigest.isEqual(expected, actual)) {
            throw Errors.forbidden("bad_file_token", "Ссылка недействительна");
        }
        Map<String, Object> claims = Json.map(new String(Base64.getUrlDecoder().decode(body), StandardCharsets.UTF_8));
        if (!op.equals(claims.get("op")) || ((Number) claims.get("exp")).longValue() < System.currentTimeMillis()) {
            throw Errors.forbidden("file_token_expired", "Срок действия ссылки истёк");
        }
        return claims;
    }

    public String downloadUrl(String key, Duration ttl) {
        return RequestInfo.baseUrl(props.internalBaseUrl()) + "/api/v1/files/" + create("get", key, null, 0, ttl);
    }

    public String uploadUrl(String token) {
        return RequestInfo.baseUrl(props.internalBaseUrl()) + "/api/v1/uploads/blob/" + token;
    }
}
