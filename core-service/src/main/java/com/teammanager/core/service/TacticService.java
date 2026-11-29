package com.teammanager.core.service;

import com.teammanager.contracts.domain.SportCode;
import com.teammanager.contracts.domain.TacticVisibility;
import com.teammanager.contracts.domain.UserRole;
import com.teammanager.contracts.events.TacticPublishedEvent;
import com.teammanager.core.common.ApiException;
import com.teammanager.core.domain.Player;
import com.teammanager.core.domain.Tactic;
import com.teammanager.core.domain.Team;
import com.teammanager.core.domain.UserAccount;
import com.teammanager.core.dto.TacticDtos.TacticRequest;
import com.teammanager.core.dto.TacticDtos.TacticResponse;
import com.teammanager.core.repository.TacticRepository;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Visibility rules:
 * <ul>
 *   <li>owner (the creating manager): always;</li>
 *   <li>other managers: only PUBLIC tactics;</li>
 *   <li>players: only TEAM/PUBLIC tactics of their own team, and only once added to a team.</li>
 * </ul>
 * Tactics the viewer may not see are reported as 404 so their existence does not leak.
 */
@Service
public class TacticService {

    private static final Pageable PUBLIC_PAGE = PageRequest.of(0, 100);
    private static final int NAME_MAX = 120;

    private final TacticRepository tactics;
    private final TeamService teamService;
    private final MembershipService membership;
    private final ApplicationEventPublisher events;

    public TacticService(TacticRepository tactics, TeamService teamService, MembershipService membership,
                         ApplicationEventPublisher events) {
        this.tactics = tactics;
        this.teamService = teamService;
        this.membership = membership;
        this.events = events;
    }

    @Transactional
    public TacticResponse create(Long managerId, Long teamId, TacticRequest request) {
        Team team = teamService.requireOwnedTeam(managerId, teamId);
        UserAccount manager = membership.requireAccount(managerId);
        Tactic tactic = tactics.saveAndFlush(new Tactic(team, manager, request.name().trim(),
                request.formation(), blankToNull(request.description()), request.instructions(),
                request.visibility()));
        publishIfShared(tactic, managerId);
        return toResponse(tactic, managerId);
    }

    @Transactional(readOnly = true)
    public List<TacticResponse> listForTeam(Long managerId, Long teamId) {
        teamService.requireOwnedTeam(managerId, teamId);
        return tactics.findByTeamIdOrderByUpdatedAtDesc(teamId).stream()
                .map(t -> toResponse(t, managerId)).toList();
    }

    /** Public tactics from every manager (optionally one sport) so managers can see what others built. */
    @Transactional(readOnly = true)
    public List<TacticResponse> listPublic(Long managerId, SportCode sport) {
        List<Tactic> found = sport == null
                ? tactics.findByVisibilityOrderByUpdatedAtDesc(TacticVisibility.PUBLIC, PUBLIC_PAGE)
                : tactics.findByVisibilityAndTeamSportCodeOrderByUpdatedAtDesc(
                        TacticVisibility.PUBLIC, sport, PUBLIC_PAGE);
        return found.stream().map(t -> toResponse(t, managerId)).toList();
    }

    /** Tactics a player may see from their own manager/team. */
    @Transactional(readOnly = true)
    public List<TacticResponse> listForPlayer(Long accountId) {
        Player player = membership.requirePlayer(accountId);
        return tactics.findByTeamIdAndVisibilityInOrderByUpdatedAtDesc(
                        player.getTeam().getId(), EnumSet.of(TacticVisibility.TEAM, TacticVisibility.PUBLIC))
                .stream().map(t -> toResponse(t, accountId)).toList();
    }

    @Transactional(readOnly = true)
    public TacticResponse get(Long viewerId, Long tacticId) {
        UserAccount viewer = membership.requireAccount(viewerId);
        return toResponse(loadVisible(viewer, tacticId), viewerId);
    }

    @Transactional
    public TacticResponse update(Long managerId, Long tacticId, TacticRequest request) {
        UserAccount manager = membership.requireAccount(managerId);
        Tactic tactic = loadVisible(manager, tacticId);
        requireOwner(tactic, managerId);
        tactic.update(request.name().trim(), request.formation(), blankToNull(request.description()),
                request.instructions(), request.visibility());
        tactics.saveAndFlush(tactic);
        publishIfShared(tactic, managerId);
        return toResponse(tactic, managerId);
    }

    @Transactional
    public void delete(Long managerId, Long tacticId) {
        UserAccount manager = membership.requireAccount(managerId);
        Tactic tactic = loadVisible(manager, tacticId);
        requireOwner(tactic, managerId);
        tactics.delete(tactic);
    }

    /** Copies a visible tactic (own or PUBLIC) into one of the manager's teams of the same sport, as PRIVATE. */
    @Transactional
    public TacticResponse cloneInto(Long managerId, Long tacticId, Long targetTeamId) {
        UserAccount manager = membership.requireAccount(managerId);
        Tactic source = loadVisible(manager, tacticId);
        Team target = teamService.requireOwnedTeam(managerId, targetTeamId);
        if (source.getTeam().getSport().getCode() != target.getSport().getCode()) {
            throw new ApiException(HttpStatus.CONFLICT, "SPORT_MISMATCH",
                    "Tactica poate fi copiată doar într-o echipă din același sport.");
        }
        String copyName = ("Copie - " + source.getName());
        if (copyName.length() > NAME_MAX) {
            copyName = copyName.substring(0, NAME_MAX);
        }
        Tactic copy = tactics.saveAndFlush(new Tactic(target, manager, copyName, source.getFormation(),
                source.getDescription(), source.getInstructions(), TacticVisibility.PRIVATE));
        return toResponse(copy, managerId);
    }

    private Tactic loadVisible(UserAccount viewer, Long tacticId) {
        // A player who was never added to a team gets the explicit "ask your manager" error.
        Player player = null;
        if (viewer.getRole() == UserRole.PLAYER) {
            player = membership.findPlayer(viewer).orElseThrow(() ->
                    new ApiException(HttpStatus.FORBIDDEN, "PLAYER_NOT_ASSIGNED",
                            MembershipService.NOT_ASSIGNED_MESSAGE));
        }
        Tactic tactic = tactics.findById(tacticId).orElseThrow(TacticService::notFound);
        if (!canView(tactic, viewer, player)) {
            throw notFound();
        }
        return tactic;
    }

    private static boolean canView(Tactic tactic, UserAccount viewer, Player viewerAsPlayer) {
        if (tactic.getCreatedBy().getId().equals(viewer.getId())) {
            return true;
        }
        if (viewer.getRole() == UserRole.MANAGER) {
            return tactic.getVisibility() == TacticVisibility.PUBLIC;
        }
        return viewerAsPlayer != null
                && viewerAsPlayer.getTeam().getId().equals(tactic.getTeam().getId())
                && tactic.getVisibility() != TacticVisibility.PRIVATE;
    }

    private static void requireOwner(Tactic tactic, Long managerId) {
        if (!tactic.getCreatedBy().getId().equals(managerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "NOT_TACTIC_OWNER",
                    "Doar managerul care a creat tactica o poate modifica sau șterge.");
        }
    }

    private void publishIfShared(Tactic tactic, Long publishedBy) {
        if (tactic.getVisibility() == TacticVisibility.PRIVATE) {
            return;
        }
        events.publishEvent(new TacticPublishedEvent(UUID.randomUUID(), tactic.getId(), tactic.getTeam().getId(),
                tactic.getName(), tactic.getFormation(), tactic.getVisibility(), publishedBy, Instant.now()));
    }

    private static TacticResponse toResponse(Tactic t, Long viewerId) {
        Team team = t.getTeam();
        return new TacticResponse(t.getId(), team.getId(), team.getName(), team.getSport().getCode(),
                t.getName(), t.getFormation(), t.getDescription(), t.getInstructions(), t.getVisibility(),
                t.getCreatedBy().getDisplayName(), t.getCreatedBy().getId().equals(viewerId),
                t.getCreatedAt(), t.getUpdatedAt());
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TACTIC_NOT_FOUND", "Tactica nu există.");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
