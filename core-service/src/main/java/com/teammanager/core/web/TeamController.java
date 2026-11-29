package com.teammanager.core.web;

import com.teammanager.core.dto.TacticDtos.TacticRequest;
import com.teammanager.core.dto.TacticDtos.TacticResponse;
import com.teammanager.core.dto.TeamDtos.AddPlayerRequest;
import com.teammanager.core.dto.TeamDtos.CreateTeamRequest;
import com.teammanager.core.dto.TeamDtos.RosterPlayerResponse;
import com.teammanager.core.dto.TeamDtos.TeamResponse;
import com.teammanager.core.security.CurrentUser;
import com.teammanager.core.service.TacticService;
import com.teammanager.core.service.TeamService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teams")
@Tag(name = "Manager - Teams", description = "MANAGER only: own teams, roster and team tactics")
public class TeamController {

    private final TeamService teamService;
    private final TacticService tacticService;

    public TeamController(TeamService teamService, TacticService tacticService) {
        this.teamService = teamService;
        this.tacticService = tacticService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a team for a sport (FOOTBALL, BASKETBALL, VOLLEYBALL)")
    public TeamResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreateTeamRequest request) {
        return teamService.createTeam(CurrentUser.id(jwt), request);
    }

    @GetMapping
    @Operation(summary = "List my teams")
    public List<TeamResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return teamService.myTeams(CurrentUser.id(jwt));
    }

    @GetMapping("/{teamId}/players")
    @Operation(summary = "Roster of one of my teams (with emails and whether each player has an account)")
    public List<RosterPlayerResponse> roster(@AuthenticationPrincipal Jwt jwt, @PathVariable Long teamId) {
        return teamService.roster(CurrentUser.id(jwt), teamId);
    }

    @PostMapping("/{teamId}/players")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a player to my team by email + name",
            description = "The player gains access as soon as an account with this email exists. Errors: "
                    + "409 PLAYER_ALREADY_ON_A_TEAM, 409 EMAIL_BELONGS_TO_MANAGER, 409 ROSTER_FULL, "
                    + "409 CONCURRENT_MODIFICATION (retry).")
    public RosterPlayerResponse addPlayer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long teamId,
                                          @Valid @RequestBody AddPlayerRequest request) {
        return teamService.addPlayer(CurrentUser.id(jwt), teamId, request);
    }

    @DeleteMapping("/{teamId}/players/{playerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove a player from my team")
    public void removePlayer(@AuthenticationPrincipal Jwt jwt, @PathVariable Long teamId,
                             @PathVariable Long playerId) {
        teamService.removePlayer(CurrentUser.id(jwt), teamId, playerId);
    }

    @PostMapping("/{teamId}/tactics")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a tactic/formation for my team (PRIVATE, TEAM or PUBLIC)")
    public TacticResponse createTactic(@AuthenticationPrincipal Jwt jwt, @PathVariable Long teamId,
                                       @Valid @RequestBody TacticRequest request) {
        return tacticService.create(CurrentUser.id(jwt), teamId, request);
    }

    @GetMapping("/{teamId}/tactics")
    @Operation(summary = "All tactics of my team")
    public List<TacticResponse> teamTactics(@AuthenticationPrincipal Jwt jwt, @PathVariable Long teamId) {
        return tacticService.listForTeam(CurrentUser.id(jwt), teamId);
    }
}
