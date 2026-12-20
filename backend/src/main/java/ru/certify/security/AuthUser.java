package ru.certify.security;

import java.util.UUID;

public record AuthUser(UUID id, String role, boolean phoneVerified, UUID sessionId) {

    public boolean isModerator() {
        return "moderator".equals(role);
    }

    public boolean isAdmin() {
        return "admin".equals(role);
    }
}
