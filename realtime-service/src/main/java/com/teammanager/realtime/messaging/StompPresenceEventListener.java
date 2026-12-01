package com.teammanager.realtime.messaging;

import com.teammanager.realtime.security.RealtimeUserPrincipal;
import com.teammanager.realtime.security.StompJwtChannelInterceptor;
import com.teammanager.realtime.state.TeamPresenceTracker;
import com.teammanager.realtime.state.TeamPresenceTracker.OnlineMember;
import java.security.Principal;
import java.util.List;
import java.util.regex.Matcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import org.springframework.web.socket.messaging.SessionSubscribeEvent;
import org.springframework.web.socket.messaging.SessionUnsubscribeEvent;

/**
 * Listens to Spring WebSocket session lifecycle events and broadcasts updated team online member lists
 * to {@code /topic/teams/{teamId}/presence} whenever a user joins or leaves a team room.
 */
@Component
public class StompPresenceEventListener {

    private static final Logger log = LoggerFactory.getLogger(StompPresenceEventListener.class);

    private final TeamPresenceTracker presenceTracker;
    private final SimpMessagingTemplate messagingTemplate;

    public StompPresenceEventListener(TeamPresenceTracker presenceTracker,
                                      SimpMessagingTemplate messagingTemplate) {
        this.presenceTracker = presenceTracker;
        this.messagingTemplate = messagingTemplate;
    }

    @EventListener
    public void onSubscribe(SessionSubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        String destination = accessor.getDestination();
        if (destination == null) {
            return;
        }
        Matcher matcher = StompJwtChannelInterceptor.TEAM_SUBSCRIBE_PATTERN.matcher(destination);
        if (!matcher.matches()) {
            return;
        }
        RealtimeUserPrincipal user = extractUser(accessor.getUser());
        if (user == null) {
            return;
        }
        Long teamId = Long.valueOf(matcher.group(1));
        if (presenceTracker.registerSubscription(accessor.getSessionId(), accessor.getSubscriptionId(), teamId, user)) {
            broadcastPresence(teamId);
        }
    }

    @EventListener
    public void onUnsubscribe(SessionUnsubscribeEvent event) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(event.getMessage());
        Long changedTeamId = presenceTracker.unregisterSubscription(
                accessor.getSessionId(), accessor.getSubscriptionId());
        if (changedTeamId != null) {
            broadcastPresence(changedTeamId);
        }
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        List<Long> changedTeams = presenceTracker.disconnectSession(event.getSessionId());
        changedTeams.forEach(this::broadcastPresence);
    }

    private void broadcastPresence(Long teamId) {
        List<OnlineMember> members = presenceTracker.onlineMembers(teamId);
        String destination = presenceDestination(teamId);
        messagingTemplate.convertAndSend(destination, members);
        log.debug("Broadcasted {} online member(s) to {}", members.size(), destination);
    }

    public static String presenceDestination(Long teamId) {
        return "/topic/teams/" + teamId + "/presence";
    }

    private static RealtimeUserPrincipal extractUser(Principal principal) {
        if (principal instanceof Authentication auth
                && auth.getPrincipal() instanceof RealtimeUserPrincipal user) {
            return user;
        }
        if (principal instanceof RealtimeUserPrincipal user) {
            return user;
        }
        return null;
    }
}
