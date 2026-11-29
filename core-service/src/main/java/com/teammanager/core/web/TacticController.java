package com.teammanager.core.web;

import com.teammanager.contracts.domain.SportCode;
import com.teammanager.core.dto.TacticDtos.TacticRequest;
import com.teammanager.core.dto.TacticDtos.TacticResponse;
import com.teammanager.core.security.CurrentUser;
import com.teammanager.core.service.TacticService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tactics")
@Tag(name = "Tactics", description = "Browse, view, edit and clone tactics")
public class TacticController {

    private final TacticService tacticService;

    public TacticController(TacticService tacticService) {
        this.tacticService = tacticService;
    }

    @GetMapping("/public")
    @Operation(summary = "[MANAGER] Browse PUBLIC tactics created by all managers",
            description = "Optional filter ?sport=FOOTBALL|BASKETBALL|VOLLEYBALL. Newest first, max 100.")
    public List<TacticResponse> publicTactics(@AuthenticationPrincipal Jwt jwt,
                                              @RequestParam(required = false) SportCode sport) {
        return tacticService.listPublic(CurrentUser.id(jwt), sport);
    }

    @GetMapping("/{tacticId}")
    @Operation(summary = "View one tactic you are allowed to see",
            description = "Owner: always. Other managers: PUBLIC. Players: TEAM/PUBLIC of their own team. "
                    + "404 TACTIC_NOT_FOUND otherwise; players not on a team get 403 PLAYER_NOT_ASSIGNED.")
    public TacticResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long tacticId) {
        return tacticService.get(CurrentUser.id(jwt), tacticId);
    }

    @PutMapping("/{tacticId}")
    @Operation(summary = "[MANAGER] Update my tactic (owner only)")
    public TacticResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long tacticId,
                                 @Valid @RequestBody TacticRequest request) {
        return tacticService.update(CurrentUser.id(jwt), tacticId, request);
    }

    @DeleteMapping("/{tacticId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "[MANAGER] Delete my tactic (owner only)")
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long tacticId) {
        tacticService.delete(CurrentUser.id(jwt), tacticId);
    }

    @PostMapping("/{tacticId}/clone")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "[MANAGER] Copy a public/own tactic into one of my teams (as PRIVATE)",
            description = "The target team must be the same sport (409 SPORT_MISMATCH).")
    public TacticResponse cloneTactic(@AuthenticationPrincipal Jwt jwt, @PathVariable Long tacticId,
                                      @RequestParam Long teamId) {
        return tacticService.cloneInto(CurrentUser.id(jwt), tacticId, teamId);
    }
}
