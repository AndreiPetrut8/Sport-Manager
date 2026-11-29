package com.teammanager.contracts.events;

import com.teammanager.contracts.domain.TacticVisibility;
import java.time.Instant;
import java.util.UUID;

/**
 * Published by core-service after a manager creates/updates a tactic that is shared (TEAM or PUBLIC).
 * Lets the realtime service notify the team that a new tactic is available.
 */
public record TacticPublishedEvent(
        UUID eventId,
        Long tacticId,
        Long teamId,
        String tacticName,
        String formation,
        TacticVisibility visibility,
        Long publishedByUserId,
        Instant occurredAt
) {
}
