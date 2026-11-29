package com.teammanager.core.service;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.contracts.events.RosterUpdatedEvent;
import com.teammanager.core.common.ApiException;
import com.teammanager.core.common.Emails;
import com.teammanager.core.domain.Player;
import com.teammanager.core.domain.Sport;
import com.teammanager.core.domain.Team;
import com.teammanager.core.domain.UserAccount;
import com.teammanager.core.dto.TeamDtos.AddPlayerRequest;
import com.teammanager.core.dto.TeamDtos.CreateTeamRequest;
import com.teammanager.core.dto.TeamDtos.RosterPlayerResponse;
import com.teammanager.core.dto.TeamDtos.TeamResponse;
import com.teammanager.core.repository.PlayerRepository;
import com.teammanager.core.repository.SportRepository;
import com.teammanager.core.repository.TeamRepository;
import com.teammanager.core.repository.UserAccountRepository;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TeamService {

    private final TeamRepository teams;
    private final SportRepository sports;
    private final PlayerRepository players;
    private final UserAccountRepository users;
    private final ApplicationEventPublisher events;

    public TeamService(TeamRepository teams, SportRepository sports, PlayerRepository players,
                       UserAccountRepository users, ApplicationEventPublisher events) {
        this.teams = teams;
        this.sports = sports;
        this.players = players;
        this.users = users;
        this.events = events;
    }

    @Transactional
    public TeamResponse createTeam(Long managerId, CreateTeamRequest request) {
        String name = request.name().trim();
        if (teams.existsByManagerIdAndNameIgnoreCase(managerId, name)) {
            throw teamNameTaken();
        }
        Sport sport = sports.findByCode(request.sportCode()).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "SPORT_NOT_FOUND", "Sportul nu există."));
        Team team = new Team(name, sport, users.getReferenceById(managerId));
        try {
            teams.saveAndFlush(team);
        } catch (DataIntegrityViolationException e) {
            throw teamNameTaken();
        }
        return toResponse(team, 0);
    }

    @Transactional(readOnly = true)
    public List<TeamResponse> myTeams(Long managerId) {
        return teams.findByManagerIdOrderByNameAsc(managerId).stream()
                .map(t -> toResponse(t, players.countByTeamId(t.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<RosterPlayerResponse> roster(Long managerId, Long teamId) {
        requireOwnedTeam(managerId, teamId);
        List<Player> roster = players.findByTeamIdOrderByFullNameAsc(teamId);
        Set<String> registeredEmails = users.findByEmailIn(roster.stream().map(Player::getEmail).toList()).stream()
                .map(UserAccount::getEmail)
                .collect(Collectors.toCollection(HashSet::new));
        return roster.stream()
                .map(p -> toRoster(p, registeredEmails.contains(p.getEmail())))
                .toList();
    }

    /**
     * Adds a roster entry (email + name). The team row is loaded with OPTIMISTIC_FORCE_INCREMENT, so two
     * concurrent additions cannot both pass the capacity check: the loser gets 409 CONCURRENT_MODIFICATION.
     */
    @Transactional
    public RosterPlayerResponse addPlayer(Long managerId, Long teamId, AddPlayerRequest request) {
        Team team = teams.findWithRosterLockByIdAndManagerId(teamId, managerId)
                .orElseThrow(TeamService::teamNotFound);
        String email = Emails.normalize(request.email());

        if (players.existsByEmail(email)) {
            throw alreadyOnTeam();
        }
        Optional<UserAccount> account = users.findByEmail(email);
        if (account.isPresent() && account.get().getRole() != UserRole.PLAYER) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_BELONGS_TO_MANAGER",
                    "Acest email aparține unui cont de manager și nu poate fi adăugat ca jucător.");
        }
        if (players.countByTeamId(teamId) >= team.getSport().getMaxRosterSize()) {
            throw new ApiException(HttpStatus.CONFLICT, "ROSTER_FULL",
                    "Lotul are deja numărul maxim de jucători pentru acest sport ("
                            + team.getSport().getMaxRosterSize() + ").");
        }

        Player player = new Player(team, email, request.fullName().trim());
        try {
            players.saveAndFlush(player);
        } catch (DataIntegrityViolationException e) {
            throw alreadyOnTeam();
        }
        publishRosterEvent(team, player, "PLAYER_ADDED");
        return toRoster(player, account.isPresent());
    }

    @Transactional
    public void removePlayer(Long managerId, Long teamId, Long playerId) {
        Team team = teams.findWithRosterLockByIdAndManagerId(teamId, managerId)
                .orElseThrow(TeamService::teamNotFound);
        Player player = players.findById(playerId)
                .filter(p -> p.getTeam().getId().equals(teamId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PLAYER_NOT_FOUND",
                        "Jucătorul nu există în această echipă."));
        players.delete(player);
        players.flush();
        publishRosterEvent(team, player, "PLAYER_REMOVED");
    }

    /** Returns the team only if it belongs to this manager (404 otherwise, so ids of others do not leak). */
    @Transactional(readOnly = true)
    public Team requireOwnedTeam(Long managerId, Long teamId) {
        return teams.findByIdAndManagerId(teamId, managerId).orElseThrow(TeamService::teamNotFound);
    }

    private void publishRosterEvent(Team team, Player player, String summary) {
        events.publishEvent(new RosterUpdatedEvent(UUID.randomUUID(), team.getId(), team.getName(),
                player.getId(), player.getStatus(), summary, Instant.now()));
    }

    private TeamResponse toResponse(Team team, long playerCount) {
        Sport sport = team.getSport();
        return new TeamResponse(team.getId(), team.getName(), sport.getCode(), sport.getName(),
                sport.getPlayersOnField(), sport.getMaxRosterSize(), playerCount);
    }

    private static RosterPlayerResponse toRoster(Player p, boolean hasAccount) {
        return new RosterPlayerResponse(p.getId(), p.getEmail(), p.getFullName(), p.getJerseyNumber(),
                p.getPosition(), p.getStatus(), hasAccount);
    }

    private static ApiException teamNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "TEAM_NOT_FOUND", "Echipa nu există.");
    }

    private static ApiException teamNameTaken() {
        return new ApiException(HttpStatus.CONFLICT, "TEAM_NAME_TAKEN", "Ai deja o echipă cu acest nume.");
    }

    private static ApiException alreadyOnTeam() {
        return new ApiException(HttpStatus.CONFLICT, "PLAYER_ALREADY_ON_A_TEAM",
                "Acest email este deja în lotul unei echipe.");
    }
}
