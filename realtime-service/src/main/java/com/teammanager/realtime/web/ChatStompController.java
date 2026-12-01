package com.teammanager.realtime.web;

import com.teammanager.realtime.dto.ChatDtos.ChatErrorPayload;
import com.teammanager.realtime.dto.ChatDtos.ChatMessageRequest;
import com.teammanager.realtime.dto.ChatDtos.ChatMessageResponse;
import com.teammanager.realtime.security.RealtimeUserPrincipal;
import com.teammanager.realtime.state.TeamChatStore;
import jakarta.validation.Valid;
import java.security.Principal;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.handler.annotation.support.MethodArgumentNotValidException;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;

/**
 * STOMP WebSocket endpoint handling direct manager-player team chat without blocking core-service.
 * Sender identity (id, name, role) is always resolved from the JWT-authenticated {@link Principal}.
 */
@Controller
public class ChatStompController {

    private static final Logger log = LoggerFactory.getLogger(ChatStompController.class);

    private final TeamChatStore chatStore;

    public ChatStompController(TeamChatStore chatStore) {
        this.chatStore = chatStore;
    }

    @MessageMapping("/teams/{teamId}/chat")
    @SendTo("/topic/teams/{teamId}/chat")
    public ChatMessageResponse sendTeamMessage(@DestinationVariable Long teamId,
                                               @Valid @Payload ChatMessageRequest request,
                                               Principal principal) {
        RealtimeUserPrincipal sender = extractUser(principal);
        ChatMessageResponse saved = chatStore.appendMessage(
                teamId,
                sender.userId(),
                sender.displayName(),
                sender.role(),
                request.content()
        );
        log.debug("Broadcasted chat messageId={} from userId={} on teamId={}",
                saved.messageId(), sender.userId(), teamId);
        return saved;
    }

    @MessageExceptionHandler(MethodArgumentNotValidException.class)
    @SendToUser("/queue/errors")
    public ChatErrorPayload handleValidationError(MethodArgumentNotValidException ex) {
        String detail = ex.getBindingResult() != null && ex.getBindingResult().getFieldError() != null
                ? ex.getBindingResult().getFieldError().getDefaultMessage()
                : "Mesaj invalid.";
        return new ChatErrorPayload("VALIDATION_ERROR", detail, Instant.now());
    }

    @MessageExceptionHandler(IllegalArgumentException.class)
    @SendToUser("/queue/errors")
    public ChatErrorPayload handleIllegalArgument(IllegalArgumentException ex) {
        return new ChatErrorPayload("INVALID_CHAT_MESSAGE", ex.getMessage(), Instant.now());
    }

    @MessageExceptionHandler(AccessDeniedException.class)
    @SendToUser("/queue/errors")
    public ChatErrorPayload handleAccessDenied(AccessDeniedException ex) {
        return new ChatErrorPayload("ACCESS_DENIED", ex.getMessage(), Instant.now());
    }

    private static RealtimeUserPrincipal extractUser(Principal principal) {
        if (principal instanceof Authentication auth
                && auth.getPrincipal() instanceof RealtimeUserPrincipal user) {
            return user;
        }
        if (principal instanceof RealtimeUserPrincipal user) {
            return user;
        }
        throw new AccessDeniedException("Utilizator neautentificat.");
    }
}
