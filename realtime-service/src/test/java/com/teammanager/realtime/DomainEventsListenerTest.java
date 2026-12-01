package com.teammanager.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.teammanager.contracts.domain.PlayerStatus;
import com.teammanager.contracts.domain.ProposalStatus;
import com.teammanager.contracts.domain.SportCode;
import com.teammanager.contracts.domain.TacticVisibility;
import com.teammanager.contracts.events.MatchScheduledEvent;
import com.teammanager.contracts.events.RosterUpdatedEvent;
import com.teammanager.contracts.events.TacticProposedEvent;
import com.teammanager.contracts.events.TacticPublishedEvent;
import com.teammanager.realtime.messaging.DomainEventsListener;
import com.teammanager.realtime.security.JwtPrincipalExtractor;
import com.teammanager.realtime.state.TeamRealtimeProjectionStore;
import com.teammanager.realtime.state.TeamRealtimeProjectionStore.TeamAlertSnapshot;
import com.teammanager.realtime.web.RealtimeFeedController;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.oauth2.jwt.Jwt;

class DomainEventsListenerTest {

    @Test
    void processesAllFourDomainEventsAndBroadcastsToTeamTopic() {
        TeamRealtimeProjectionStore store = new TeamRealtimeProjectionStore();
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
        DomainEventsListener listener = new DomainEventsListener(store, template);
        RealtimeFeedController controller = new RealtimeFeedController(
                store,
                new JwtPrincipalExtractor(),
                (user, teamId) -> true
        );

        Instant now = Instant.now();
        listener.onRosterUpdated(new RosterUpdatedEvent(
                UUID.randomUUID(), 10L, "FC Test", 5L, PlayerStatus.AVAILABLE, "PLAYER_ADDED", now));
        listener.onMatchScheduled(new MatchScheduledEvent(
                UUID.randomUUID(), 20L, 10L, SportCode.FOOTBALL, "CS Rapid", now.plusSeconds(3600), now));
        listener.onTacticProposed(new TacticProposedEvent(
                UUID.randomUUID(), 30L, 20L, 10L, "4-3-3", ProposalStatus.PENDING, "tactical-agent", now));
        listener.onTacticPublished(new TacticPublishedEvent(
                UUID.randomUUID(), 40L, 10L, "Presing sus", "4-2-3-1", TacticVisibility.TEAM, 1L, now));

        Jwt testJwt = Jwt.withTokenValue("tok")
                .header("alg", "HS256")
                .subject("1")
                .claim("role", "MANAGER")
                .claim("email", "coach@test.dev")
                .claim("name", "Coach")
                .build();

        List<TeamAlertSnapshot> alerts = controller.teamAlerts(testJwt, 10L);
        assertThat(alerts).hasSize(4);
        assertThat(alerts)
                .extracting(TeamAlertSnapshot::type)
                .containsExactly("TACTIC_PUBLISHED", "TACTIC_PROPOSED", "MATCH_SCHEDULED", "ROSTER_UPDATED");

        ArgumentCaptor<TeamAlertSnapshot> captor = ArgumentCaptor.forClass(TeamAlertSnapshot.class);
        verify(template, times(4)).convertAndSend(eq("/topic/teams/10/alerts"), captor.capture());
        assertThat(captor.getAllValues()).hasSize(4);
        verifyNoMoreInteractions(template);
    }

    @Test
    void ignoresDuplicateDeliveriesWithSameEventId() {
        TeamRealtimeProjectionStore store = new TeamRealtimeProjectionStore();
        SimpMessagingTemplate template = mock(SimpMessagingTemplate.class);
        DomainEventsListener listener = new DomainEventsListener(store, template);

        UUID eventId = UUID.randomUUID();
        RosterUpdatedEvent event = new RosterUpdatedEvent(
                eventId, 7L, "BC Nord", 2L, PlayerStatus.INJURED, "PLAYER_PROFILE_UPDATED", Instant.now());

        listener.onRosterUpdated(event);
        listener.onRosterUpdated(event);

        assertThat(store.recentAlerts(7L)).hasSize(1);
        verify(template, times(1)).convertAndSend(eq("/topic/teams/7/alerts"),
                org.mockito.ArgumentMatchers.any(TeamAlertSnapshot.class));
        verifyNoMoreInteractions(template);
    }
}
