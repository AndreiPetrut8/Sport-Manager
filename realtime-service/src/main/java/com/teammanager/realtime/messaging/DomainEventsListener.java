package com.teammanager.realtime.messaging;

import com.teammanager.contracts.events.MatchScheduledEvent;
import com.teammanager.contracts.events.RosterUpdatedEvent;
import com.teammanager.contracts.events.TacticProposedEvent;
import com.teammanager.contracts.events.TacticPublishedEvent;
import com.teammanager.contracts.messaging.MessagingTopology;
import com.teammanager.realtime.state.TeamRealtimeProjectionStore;
import com.teammanager.realtime.state.TeamRealtimeProjectionStore.TeamAlertSnapshot;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitHandler;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

/**
 * Consumes domain events emitted by core-service on RabbitMQ, updates the lock-free team projection,
 * and pushes instant STOMP notifications to subscribed team clients.
 */
@Component
@RabbitListener(queues = MessagingTopology.QUEUE_REALTIME_EVENTS)
public class DomainEventsListener {

    private static final Logger log = LoggerFactory.getLogger(DomainEventsListener.class);

    private final TeamRealtimeProjectionStore projectionStore;
    private final SimpMessagingTemplate messagingTemplate;

    public DomainEventsListener(TeamRealtimeProjectionStore projectionStore,
                                SimpMessagingTemplate messagingTemplate) {
        this.projectionStore = projectionStore;
        this.messagingTemplate = messagingTemplate;
    }

    @RabbitHandler
    public void onRosterUpdated(RosterUpdatedEvent event) {
        String message = switch (event.summary()) {
            case "PLAYER_ADDED" -> "Un nou jucător a fost adăugat în lotul echipei " + event.teamName() + ".";
            case "PLAYER_REMOVED" -> "Un jucător a fost scos din lotul echipei " + event.teamName() + ".";
            case "PLAYER_PROFILE_UPDATED" -> "Profilul unui jucător din " + event.teamName() + " a fost actualizat.";
            default -> "Actualizare lot (" + event.summary() + ") pentru echipa " + event.teamName() + ".";
        };
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("teamName", event.teamName());
        metadata.put("playerId", event.playerId());
        if (event.playerStatus() != null) {
            metadata.put("playerStatus", event.playerStatus().name());
        }
        metadata.put("summary", event.summary());

        recordAndBroadcast(event.eventId(), event.teamId(), "ROSTER_UPDATED", message, metadata, event.occurredAt());
    }

    @RabbitHandler
    public void onMatchScheduled(MatchScheduledEvent event) {
        String message = "Meci programat contra " + event.opponentName() + " (" + event.sportCode() + ").";
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("matchId", event.matchId());
        if (event.sportCode() != null) {
            metadata.put("sportCode", event.sportCode().name());
        }
        metadata.put("opponentName", event.opponentName());
        if (event.scheduledAt() != null) {
            metadata.put("scheduledAt", event.scheduledAt().toString());
        }

        recordAndBroadcast(event.eventId(), event.teamId(), "MATCH_SCHEDULED", message, metadata, event.occurredAt());
    }

    @RabbitHandler
    public void onTacticProposed(TacticProposedEvent event) {
        String message = "Propunere tactică nouă (" + event.formation() + ") din partea " + event.proposedBy() + ".";
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("proposalId", event.proposalId());
        metadata.put("matchId", event.matchId());
        metadata.put("formation", event.formation());
        if (event.status() != null) {
            metadata.put("status", event.status().name());
        }
        metadata.put("proposedBy", event.proposedBy());

        recordAndBroadcast(event.eventId(), event.teamId(), "TACTIC_PROPOSED", message, metadata, event.occurredAt());
    }

    @RabbitHandler
    public void onTacticPublished(TacticPublishedEvent event) {
        String message = "Tactică nouă publicată: " + event.tacticName() + " (" + event.formation() + ").";
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("tacticId", event.tacticId());
        metadata.put("tacticName", event.tacticName());
        metadata.put("formation", event.formation());
        if (event.visibility() != null) {
            metadata.put("visibility", event.visibility().name());
        }
        metadata.put("publishedByUserId", event.publishedByUserId());

        recordAndBroadcast(event.eventId(), event.teamId(), "TACTIC_PUBLISHED", message, metadata, event.occurredAt());
    }

    private void recordAndBroadcast(UUID eventId, Long teamId, String type, String message,
                                    Map<String, Object> metadata, Instant occurredAt) {
        projectionStore.recordEvent(eventId, teamId, type, message, metadata, occurredAt)
                .ifPresentOrElse(snapshot -> {
                    String destination = alertsDestination(teamId);
                    messagingTemplate.convertAndSend(destination, snapshot);
                    log.debug("Broadcasted {} eventId={} to {}", type, eventId, destination);
                }, () -> log.debug("Ignored duplicate domain event {} eventId={}", type, eventId));
    }

    public static String alertsDestination(Long teamId) {
        return "/topic/teams/" + teamId + "/alerts";
    }
}
