package com.teammanager.realtime.state;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import org.springframework.stereotype.Component;

/**
 * Thread-safe in-memory read projection built exclusively from RabbitMQ domain events
 * (respecting the Single-Source-of-Truth rule: realtime-service never touches core-db).
 * Concurrent RabbitMQ listener threads write alerts idempotently while WebSocket/HTTP threads read atomic snapshots.
 */
@Component
public class TeamRealtimeProjectionStore {

    private static final int MAX_RECENT_ALERTS_PER_TEAM = 50;
    private static final int MAX_TRACKED_EVENT_IDS = 10_000;

    private final ConcurrentHashMap<Long, TeamAlertBuffer> alertsByTeam = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, Boolean> processedEventIds = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<UUID> processedEventOrder = new ConcurrentLinkedDeque<>();

    /**
     * Records a domain event idempotently using its {@code eventId}.
     *
     * @return the stored alert snapshot if the event is new, or empty if it was already processed
     */
    public Optional<TeamAlertSnapshot> recordEvent(UUID eventId, Long teamId, String type, String message,
                                                   Map<String, Object> metadata, Instant occurredAt) {
        if (eventId == null || teamId == null) {
            throw new IllegalArgumentException("eventId and teamId must not be null");
        }
        if (processedEventIds.putIfAbsent(eventId, Boolean.TRUE) != null) {
            return Optional.empty();
        }
        trackBoundedEventId(eventId);

        Map<String, Object> safeMetadata = (metadata == null || metadata.isEmpty())
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
        Instant timestamp = occurredAt != null ? occurredAt : Instant.now();
        TeamAlertSnapshot snapshot = new TeamAlertSnapshot(eventId, teamId, type, message, safeMetadata, timestamp);

        TeamAlertBuffer buffer = alertsByTeam.computeIfAbsent(teamId, ignored -> new TeamAlertBuffer());
        buffer.prepend(snapshot);
        return Optional.of(snapshot);
    }

    public void appendAlert(Long teamId, String type, String message, Instant occurredAt) {
        recordEvent(UUID.randomUUID(), teamId, type, message, Map.of(), occurredAt);
    }

    public List<TeamAlertSnapshot> recentAlerts(Long teamId) {
        TeamAlertBuffer buffer = alertsByTeam.get(teamId);
        return buffer == null ? List.of() : buffer.snapshot();
    }

    private void trackBoundedEventId(UUID eventId) {
        processedEventOrder.addLast(eventId);
        while (processedEventOrder.size() > MAX_TRACKED_EVENT_IDS) {
            UUID oldest = processedEventOrder.pollFirst();
            if (oldest != null) {
                processedEventIds.remove(oldest);
            }
        }
    }

    private static final class TeamAlertBuffer {
        private final Deque<TeamAlertSnapshot> alerts = new ArrayDeque<>(MAX_RECENT_ALERTS_PER_TEAM + 1);

        synchronized void prepend(TeamAlertSnapshot snapshot) {
            alerts.addFirst(snapshot);
            if (alerts.size() > MAX_RECENT_ALERTS_PER_TEAM) {
                alerts.removeLast();
            }
        }

        synchronized List<TeamAlertSnapshot> snapshot() {
            return List.copyOf(alerts);
        }
    }

    public record TeamAlertSnapshot(
            UUID eventId,
            Long teamId,
            String type,
            String message,
            Map<String, Object> metadata,
            Instant occurredAt
    ) {
    }
}
