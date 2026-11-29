package com.teammanager.core.service;

import com.teammanager.contracts.events.RosterUpdatedEvent;
import com.teammanager.core.common.ApiException;
import com.teammanager.core.domain.Player;
import com.teammanager.core.dto.TeamDtos.MyTeamResponse;
import com.teammanager.core.dto.TeamDtos.PlayerProfileRequest;
import com.teammanager.core.dto.TeamDtos.PlayerProfileResponse;
import com.teammanager.core.dto.TeamDtos.TeammateResponse;
import com.teammanager.core.repository.PlayerRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Self-service for a player who has been added to a team: settings and own team view. */
@Service
public class PlayerSelfService {

    private final MembershipService membership;
    private final PlayerRepository players;
    private final ApplicationEventPublisher events;

    public PlayerSelfService(MembershipService membership, PlayerRepository players,
                             ApplicationEventPublisher events) {
        this.membership = membership;
        this.players = players;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public PlayerProfileResponse profile(Long accountId) {
        return toProfile(membership.requirePlayer(accountId));
    }

    /**
     * Full replace of position, jersey number and attributes (nulls clear the value).
     * Jersey numbers are unique per team: checked up-front for a friendly error and enforced by a DB unique
     * constraint for the concurrent case.
     */
    @Transactional
    public PlayerProfileResponse updateProfile(Long accountId, PlayerProfileRequest request) {
        Player player = membership.requirePlayer(accountId);
        Long teamId = player.getTeam().getId();

        Integer jersey = request.jerseyNumber();
        if (jersey != null && players.existsByTeamIdAndJerseyNumberAndIdNot(teamId, jersey, player.getId())) {
            throw jerseyTaken(jersey);
        }
        player.setPosition(blankToNull(request.position()));
        player.setJerseyNumber(jersey);
        player.setAttributes(request.attributes());
        try {
            players.saveAndFlush(player);
        } catch (DataIntegrityViolationException e) {
            throw jerseyTaken(jersey);
        }
        events.publishEvent(new RosterUpdatedEvent(UUID.randomUUID(), teamId, player.getTeam().getName(),
                player.getId(), player.getStatus(), "PLAYER_PROFILE_UPDATED", Instant.now()));
        return toProfile(player);
    }

    @Transactional(readOnly = true)
    public MyTeamResponse myTeam(Long accountId) {
        Player me = membership.requirePlayer(accountId);
        var team = me.getTeam();
        var roster = players.findByTeamIdOrderByFullNameAsc(team.getId()).stream()
                .map(p -> new TeammateResponse(p.getFullName(), p.getJerseyNumber(), p.getPosition()))
                .toList();
        return new MyTeamResponse(team.getId(), team.getName(), team.getSport().getCode(),
                team.getManager().getDisplayName(), roster);
    }

    private static PlayerProfileResponse toProfile(Player p) {
        return new PlayerProfileResponse(p.getId(), p.getEmail(), p.getFullName(), p.getPosition(),
                p.getJerseyNumber(), p.getStatus(), p.getAttributes(), p.getTeam().getId(), p.getTeam().getName());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ApiException jerseyTaken(Integer jersey) {
        return new ApiException(HttpStatus.CONFLICT, "JERSEY_NUMBER_TAKEN",
                "Numărul " + jersey + " este deja luat de alt coechipier.");
    }
}
