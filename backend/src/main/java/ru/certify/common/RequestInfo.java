package ru.certify.common;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.HashMap;
import java.util.Map;

public final class RequestInfo {

    private RequestInfo() {
    }

    public static HttpServletRequest current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }

    public static String ip() {
        HttpServletRequest request = current();
        return request == null ? null : request.getRemoteAddr();
    }

    public static String userAgent() {
        HttpServletRequest request = current();
        if (request == null) {
            return null;
        }
        String ua = request.getHeader("User-Agent");
        if (ua != null && ua.length() > 200) {
            ua = ua.substring(0, 200);
        }
        return ua;
    }

    public static Map<String, Object> clientDetails() {
        Map<String, Object> map = new HashMap<>();
        String ip = ip();
        String ua = userAgent();
        if (ip != null) {
            map.put("ip", ip);
        }
        if (ua != null) {
            map.put("device", ua);
        }
        return map;
    }

    public static String baseUrl(String fallback) {
        if (current() == null) {
            return fallback;
        }
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
    }
}
