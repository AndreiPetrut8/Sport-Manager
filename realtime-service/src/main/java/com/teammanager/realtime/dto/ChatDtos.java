package com.teammanager.realtime.dto;

import com.teammanager.contracts.domain.UserRole;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class ChatDtos {

    private ChatDtos() {
    }

    public record ChatMessageRequest(
            @NotBlank(message = "Mesajul nu poate fi gol.")
            @Size(max = 1000, message = "Mesajul poate avea cel mult 1000 de caractere.")
            String content
    ) {
    }

    public record ChatMessageResponse(
            UUID messageId,
            Long teamId,
            Long senderId,
            String senderName,
            UserRole senderRole,
            String content,
            Instant sentAt
    ) {
    }

    public record ChatErrorPayload(
            String code,
            String message,
            Instant timestamp
    ) {
    }
}
