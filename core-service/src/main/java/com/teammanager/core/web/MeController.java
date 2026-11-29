package com.teammanager.core.web;

import com.teammanager.core.dto.MeDtos.MeResponse;
import com.teammanager.core.dto.TacticDtos.TacticResponse;
import com.teammanager.core.dto.TeamDtos.MyTeamResponse;
import com.teammanager.core.dto.TeamDtos.PlayerProfileRequest;
import com.teammanager.core.dto.TeamDtos.PlayerProfileResponse;
import com.teammanager.core.security.CurrentUser;
import com.teammanager.core.service.MeService;
import com.teammanager.core.service.PlayerSelfService;
import com.teammanager.core.service.TacticService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Me / Player", description = "Current user, and player self-service (requires being added by a manager)")
public class MeController {

    private final MeService meService;
    private final PlayerSelfService playerService;
    private final TacticService tacticService;

    public MeController(MeService meService, PlayerSelfService playerService, TacticService tacticService) {
        this.meService = meService;
        this.playerService = playerService;
        this.tacticService = tacticService;
    }

    @GetMapping
    @Operation(summary = "Who am I? Players get their membership status, managers get their teams",
            description = "For a player not yet on a roster, membership.status is NOT_ADDED with a message to show "
                    + "(\"you must be added by a manager first\").")
    public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        return meService.me(CurrentUser.id(jwt));
    }

    @GetMapping("/player-profile")
    @Operation(summary = "[PLAYER] Read my player settings",
            description = "403 PLAYER_NOT_ASSIGNED until a manager adds this email to a team.")
    public PlayerProfileResponse profile(@AuthenticationPrincipal Jwt jwt) {
        return playerService.profile(CurrentUser.id(jwt));
    }

    @PutMapping("/player-profile")
    @Operation(summary = "[PLAYER] Update main position, jersey number and attributes",
            description = "Full replace: null clears a value. 409 JERSEY_NUMBER_TAKEN if a teammate has the number.")
    public PlayerProfileResponse updateProfile(@AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody PlayerProfileRequest request) {
        return playerService.updateProfile(CurrentUser.id(jwt), request);
    }

    @GetMapping("/team")
    @Operation(summary = "[PLAYER] My team: manager name and teammates (no emails)")
    public MyTeamResponse myTeam(@AuthenticationPrincipal Jwt jwt) {
        return playerService.myTeam(CurrentUser.id(jwt));
    }

    @GetMapping("/team/tactics")
    @Operation(summary = "[PLAYER] Tactics my manager shared with the team (TEAM or PUBLIC)")
    public List<TacticResponse> myTeamTactics(@AuthenticationPrincipal Jwt jwt) {
        return tacticService.listForPlayer(CurrentUser.id(jwt));
    }
}
