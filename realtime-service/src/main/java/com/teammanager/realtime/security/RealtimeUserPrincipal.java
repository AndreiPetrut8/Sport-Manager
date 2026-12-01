package com.teammanager.realtime.security;

import com.teammanager.contracts.domain.UserRole;
import java.security.Principal;

/**
 * Authenticated identity extracted from the HS256 JWT issued by core-service.
 * {@link #getName()} returns the numeric user id so STOMP user destinations route deterministically.
 */
public record RealtimeUserPrincipal(
        Long userId,
        String email,
        String displayName,
        UserRole role,
        String tokenValue
) implements Principal {

    @Override
    public String getName() {
        return String.valueOf(userId);
    }
}
