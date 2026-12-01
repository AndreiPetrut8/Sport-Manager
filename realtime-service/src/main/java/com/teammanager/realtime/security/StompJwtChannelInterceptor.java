package com.teammanager.realtime.security;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

/**
 * Authenticates STOMP CONNECT frames using the shared JWT secret and enforces team membership
 * on STOMP SUBSCRIBE and SEND frames before messages reach the broker or controllers.
 */
@Component
public class StompJwtChannelInterceptor implements ChannelInterceptor {

    public static final Pattern TEAM_SUBSCRIBE_PATTERN =
            Pattern.compile("^/topic/teams/(\\d+)/(alerts|chat|presence)$");
    private static final Pattern TEAM_SEND_PATTERN =
            Pattern.compile("^/app/teams/(\\d+)/chat$");

    private final JwtDecoder jwtDecoder;
    private final JwtPrincipalExtractor principalExtractor;
    private final TeamAccessVerifier teamAccessVerifier;

    public StompJwtChannelInterceptor(JwtDecoder jwtDecoder,
                                      JwtPrincipalExtractor principalExtractor,
                                      TeamAccessVerifier teamAccessVerifier) {
        this.jwtDecoder = jwtDecoder;
        this.principalExtractor = principalExtractor;
        this.teamAccessVerifier = teamAccessVerifier;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }
        StompCommand command = accessor.getCommand();
        if (StompCommand.CONNECT.equals(command)) {
            authenticateConnect(accessor);
        } else if (StompCommand.SUBSCRIBE.equals(command)) {
            authorizeSubscribe(accessor);
        } else if (StompCommand.SEND.equals(command)) {
            authorizeSend(accessor);
        }
        return message;
    }

    private void authenticateConnect(StompHeaderAccessor accessor) {
        String rawHeader = extractAuthorizationHeader(accessor);
        if (rawHeader == null || !rawHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            throw new AccessDeniedException("Lipsește token-ul Bearer JWT la conectarea STOMP.");
        }
        String token = rawHeader.substring(7).trim();
        if (token.isEmpty()) {
            throw new AccessDeniedException("Token JWT gol.");
        }
        Jwt jwt;
        try {
            jwt = jwtDecoder.decode(token);
        } catch (JwtException ex) {
            throw new AccessDeniedException("Token JWT invalid sau expirat.", ex);
        }
        Authentication authentication = principalExtractor.toAuthentication(jwt);
        accessor.setUser(authentication);
    }

    private void authorizeSubscribe(StompHeaderAccessor accessor) {
        RealtimeUserPrincipal user = requireAuthenticatedUser(accessor);
        String destination = accessor.getDestination();
        if (destination == null) {
            throw new AccessDeniedException("Destinație STOMP invalidă.");
        }
        if (destination.startsWith("/user/queue/")) {
            return;
        }
        Matcher matcher = TEAM_SUBSCRIBE_PATTERN.matcher(destination);
        if (!matcher.matches()) {
            throw new AccessDeniedException("Abonare nepermisă la destinația: " + destination);
        }
        Long teamId = Long.valueOf(matcher.group(1));
        if (!teamAccessVerifier.hasTeamAccess(user, teamId)) {
            throw new AccessDeniedException("Nu ai acces la canalul acestei echipe.");
        }
    }

    private void authorizeSend(StompHeaderAccessor accessor) {
        RealtimeUserPrincipal user = requireAuthenticatedUser(accessor);
        String destination = accessor.getDestination();
        if (destination == null) {
            throw new AccessDeniedException("Destinație STOMP invalidă.");
        }
        Matcher matcher = TEAM_SEND_PATTERN.matcher(destination);
        if (!matcher.matches()) {
            throw new AccessDeniedException("Trimitere nepermisă către destinația: " + destination);
        }
        Long teamId = Long.valueOf(matcher.group(1));
        if (!teamAccessVerifier.hasTeamAccess(user, teamId)) {
            throw new AccessDeniedException("Nu ai acces să trimiți mesaje în această echipă.");
        }
    }

    private static RealtimeUserPrincipal requireAuthenticatedUser(StompHeaderAccessor accessor) {
        if (accessor.getUser() instanceof Authentication auth
                && auth.getPrincipal() instanceof RealtimeUserPrincipal principal) {
            return principal;
        }
        throw new AccessDeniedException("Conexiune STOMP neautentificată.");
    }

    private static String extractAuthorizationHeader(StompHeaderAccessor accessor) {
        List<String> values = accessor.getNativeHeader("Authorization");
        if (values == null || values.isEmpty()) {
            values = accessor.getNativeHeader("authorization");
        }
        return (values == null || values.isEmpty()) ? null : values.get(0);
    }
}
