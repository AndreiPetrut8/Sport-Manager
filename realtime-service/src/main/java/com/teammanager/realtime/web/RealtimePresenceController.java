package com.teammanager.realtime.web;

import com.teammanager.realtime.security.JwtPrincipalExtractor;
import com.teammanager.realtime.security.TeamAccessVerifier;
import com.teammanager.realtime.state.TeamPresenceTracker;
import com.teammanager.realtime.state.TeamPresenceTracker.OnlineMember;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/realtime")
@Tag(name = "Realtime Presence", description = "Currently connected users per team")
public class RealtimePresenceController {

    private final TeamPresenceTracker presenceTracker;
    private final JwtPrincipalExtractor principalExtractor;
    private final TeamAccessVerifier teamAccessVerifier;

    public RealtimePresenceController(TeamPresenceTracker presenceTracker,
                                      JwtPrincipalExtractor principalExtractor,
                                      TeamAccessVerifier teamAccessVerifier) {
        this.presenceTracker = presenceTracker;
        this.principalExtractor = principalExtractor;
        this.teamAccessVerifier = teamAccessVerifier;
    }

    @GetMapping("/teams/{teamId}/presence")
    @Operation(summary = "List users currently connected to a team's WebSocket channels")
    public List<OnlineMember> onlineMembers(@AuthenticationPrincipal Jwt jwt, @PathVariable Long teamId) {
        teamAccessVerifier.assertTeamAccess(principalExtractor.fromJwt(jwt), teamId);
        return presenceTracker.onlineMembers(teamId);
    }
}
