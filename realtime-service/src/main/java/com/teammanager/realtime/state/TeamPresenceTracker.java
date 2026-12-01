package com.teammanager.realtime.state;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.realtime.security.RealtimeUserPrincipal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Thread-safe tracker of currently connected users per team across WebSocket STOMP sessions.
 * Tracks individual subscription IDs per session so multi-channel subscriptions (alerts + chat + presence)
 * and multiple browser tabs are handled accurately without premature offline transitions.
 */
@Component
public class TeamPresenceTracker {

    private final ConcurrentHashMap<Long, TeamPresenceRoom> roomsByTeam = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Map<String, SubscriptionEntry>> subscriptionsBySession =
            new ConcurrentHashMap<>();

    /**
     * Records a STOMP subscription for a team channel.
     *
     * @return true if the visible set of online members for {@code teamId} changed
     */
    public boolean registerSubscription(String sessionId, String subscriptionId, Long teamId,
                                        RealtimeUserPrincipal user) {
        if (sessionId == null || teamId == null || user == null) {
            return false;
        }
        String subKey = subscriptionId != null ? subscriptionId : "default-" + teamId;
        Map<String, SubscriptionEntry> sessionSubs =
                subscriptionsBySession.computeIfAbsent(sessionId, ignored -> new ConcurrentHashMap<>());
        sessionSubs.put(subKey, new SubscriptionEntry(teamId, user));

        TeamPresenceRoom room = roomsByTeam.computeIfAbsent(teamId, ignored -> new TeamPresenceRoom());
        return room.addSession(sessionId, user);
    }

    /**
     * Removes a single STOMP subscription for a session.
     *
     * @return the affected {@code teamId} if the visible online roster changed, or {@code null} otherwise
     */
    public Long unregisterSubscription(String sessionId, String subscriptionId) {
        if (sessionId == null || subscriptionId == null) {
            return null;
        }
        Map<String, SubscriptionEntry> sessionSubs = subscriptionsBySession.get(sessionId);
        if (sessionSubs == null) {
            return null;
        }
        SubscriptionEntry removed = sessionSubs.remove(subscriptionId);
        if (removed == null) {
            return null;
        }
        boolean stillSubscribedToSameTeam = sessionSubs.values().stream()
                .anyMatch(entry -> entry.teamId().equals(removed.teamId()));
        if (stillSubscribedToSameTeam) {
            return null;
        }
        TeamPresenceRoom room = roomsByTeam.get(removed.teamId());
        if (room != null && room.removeSession(sessionId, removed.user().userId())) {
            return removed.teamId();
        }
        return null;
    }

    /**
     * Removes all team memberships associated with a disconnected WebSocket session.
     *
     * @return list of team IDs whose visible online member list changed
     */
    public List<Long> disconnectSession(String sessionId) {
        if (sessionId == null) {
            return List.of();
        }
        Map<String, SubscriptionEntry> sessionSubs = subscriptionsBySession.remove(sessionId);
        if (sessionSubs == null || sessionSubs.isEmpty()) {
            return List.of();
        }
        Set<Long> changedTeams = new HashSet<>();
        Map<Long, Long> teamToUser = new HashMap<>();
        for (SubscriptionEntry entry : sessionSubs.values()) {
            teamToUser.put(entry.teamId(), entry.user().userId());
        }
        for (Map.Entry<Long, Long> entry : teamToUser.entrySet()) {
            TeamPresenceRoom room = roomsByTeam.get(entry.getKey());
            if (room != null && room.removeSession(sessionId, entry.getValue())) {
                changedTeams.add(entry.getKey());
            }
        }
        return List.copyOf(changedTeams);
    }

    public List<OnlineMember> onlineMembers(Long teamId) {
        TeamPresenceRoom room = roomsByTeam.get(teamId);
        return room == null ? List.of() : room.snapshot();
    }

    private record SubscriptionEntry(Long teamId, RealtimeUserPrincipal user) {
    }

    private static final class TeamPresenceRoom {
        private final Map<Long, UserSessions> users = new HashMap<>();

        synchronized boolean addSession(String sessionId, RealtimeUserPrincipal user) {
            UserSessions existing = users.get(user.userId());
            if (existing == null) {
                UserSessions created = new UserSessions(
                        new OnlineMember(user.userId(), user.displayName(), user.role()));
                created.sessionIds().add(sessionId);
                users.put(user.userId(), created);
                return true;
            }
            existing.sessionIds().add(sessionId);
            return false;
        }

        synchronized boolean removeSession(String sessionId, Long userId) {
            UserSessions existing = users.get(userId);
            if (existing == null) {
                return false;
            }
            existing.sessionIds().remove(sessionId);
            if (existing.sessionIds().isEmpty()) {
                users.remove(userId);
                return true;
            }
            return false;
        }

        synchronized List<OnlineMember> snapshot() {
            return users.values().stream()
                    .map(UserSessions::member)
                    .sorted(Comparator.comparing(OnlineMember::role).thenComparing(OnlineMember::displayName))
                    .toList();
        }
    }

    private record UserSessions(OnlineMember member, Set<String> sessionIds) {
        private UserSessions(OnlineMember member) {
            this(member, new HashSet<>());
        }
    }

    public record OnlineMember(Long userId, String displayName, UserRole role) {
    }
}
