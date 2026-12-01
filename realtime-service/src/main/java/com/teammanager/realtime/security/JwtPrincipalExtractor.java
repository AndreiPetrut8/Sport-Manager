package com.teammanager.realtime.security;

import com.teammanager.contracts.domain.UserRole;
import java.util.List;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Converts a validated {@link Jwt} (issued by core-service with claims sub, email, name, role)
 * into a {@link RealtimeUserPrincipal} and Spring Security {@link Authentication}.
 */
@Component
public class JwtPrincipalExtractor {

    public static final String EXPECTED_ISSUER = "team-manager-core";

    public RealtimeUserPrincipal fromJwt(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) {
            throw new AccessDeniedException("Token JWT invalid: lipsește subiectul.");
        }
        Long userId;
        try {
            userId = Long.valueOf(jwt.getSubject());
        } catch (NumberFormatException ex) {
            throw new AccessDeniedException("Token JWT invalid: subiect invalid.");
        }
        String roleClaim = jwt.getClaimAsString("role");
        if (roleClaim == null) {
            throw new AccessDeniedException("Token JWT invalid: lipsește rolul.");
        }
        UserRole role;
        try {
            role = UserRole.valueOf(roleClaim);
        } catch (IllegalArgumentException ex) {
            throw new AccessDeniedException("Token JWT invalid: rol necunoscut.");
        }
        String email = jwt.getClaimAsString("email");
        String displayName = jwt.getClaimAsString("name");
        if (displayName == null || displayName.isBlank()) {
            displayName = email != null ? email : "Utilizator #" + userId;
        }
        return new RealtimeUserPrincipal(userId, email, displayName, role, jwt.getTokenValue());
    }

    public Authentication toAuthentication(Jwt jwt) {
        RealtimeUserPrincipal principal = fromJwt(jwt);
        var authority = new SimpleGrantedAuthority("ROLE_" + principal.role().name());
        return new UsernamePasswordAuthenticationToken(principal, jwt, List.of(authority));
    }
}
