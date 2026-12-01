package com.teammanager.realtime.web;

import com.teammanager.realtime.security.JwtPrincipalExtractor;
import com.teammanager.realtime.security.TeamAccessVerifier;
import com.teammanager.realtime.state.TeamRealtimeProjectionStore;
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
@Tag(name = "Realtime Feed", description = "Event-projected alerts and WebSocket server diagnostics")
public class RealtimeFeedController {

    private final TeamRealtimeProjectionStore projectionStore;
    private final JwtPrincipalExtractor principalExtractor;
    private final TeamAccessVerifier teamAccessVerifier;

    public RealtimeFeedController(TeamRealtimeProjectionStore projectionStore,
                                  JwtPrincipalExtractor principalExtractor,
                                  TeamAccessVerifier teamAccessVerifier) {
        this.projectionStore = projectionStore;
        this.principalExtractor = principalExtractor;
        this.teamAccessVerifier = teamAccessVerifier;
    }

    @GetMapping("/teams/{teamId}/alerts")
    @Operation(summary = "Read recent event-driven team alerts from the local thread-safe projection")
    public List<TeamRealtimeProjectionStore.TeamAlertSnapshot> teamAlerts(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long teamId) {
        teamAccessVerifier.assertTeamAccess(principalExtractor.fromJwt(jwt), teamId);
        return projectionStore.recentAlerts(teamId);
    }
}
