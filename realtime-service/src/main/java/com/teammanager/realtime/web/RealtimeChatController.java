package com.teammanager.realtime.web;

import com.teammanager.realtime.dto.ChatDtos.ChatMessageResponse;
import com.teammanager.realtime.security.JwtPrincipalExtractor;
import com.teammanager.realtime.security.TeamAccessVerifier;
import com.teammanager.realtime.state.TeamChatStore;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/realtime")
@Tag(name = "Realtime Chat", description = "In-memory chat history for team rooms")
public class RealtimeChatController {

    private final TeamChatStore chatStore;
    private final JwtPrincipalExtractor principalExtractor;
    private final TeamAccessVerifier teamAccessVerifier;

    public RealtimeChatController(TeamChatStore chatStore,
                                  JwtPrincipalExtractor principalExtractor,
                                  TeamAccessVerifier teamAccessVerifier) {
        this.chatStore = chatStore;
        this.principalExtractor = principalExtractor;
        this.teamAccessVerifier = teamAccessVerifier;
    }

    @GetMapping("/teams/{teamId}/chat")
    @Operation(summary = "Read recent chat messages for a team (oldest to newest)")
    public List<ChatMessageResponse> teamChatHistory(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long teamId,
            @RequestParam(defaultValue = "50") int limit) {
        teamAccessVerifier.assertTeamAccess(principalExtractor.fromJwt(jwt), teamId);
        return chatStore.recentMessages(teamId, limit);
    }
}
