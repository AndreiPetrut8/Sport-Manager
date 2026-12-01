package com.teammanager.realtime.state;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.realtime.dto.ChatDtos.ChatMessageResponse;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Thread-safe, bounded in-memory chat history per team.
 * Uses per-team synchronization over an {@link ArrayDeque} so concurrent writes on different teams
 * never contend while capacity eviction and chronological ordering remain strictly atomic per team.
 */
@Component
public class TeamChatStore {

    public static final int MAX_MESSAGES_PER_TEAM = 200;
    public static final int MAX_CONTENT_LENGTH = 1000;

    private final ConcurrentHashMap<Long, TeamMessageBuffer> messagesByTeam = new ConcurrentHashMap<>();

    public ChatMessageResponse appendMessage(Long teamId, Long senderId, String senderName,
                                             UserRole senderRole, String content) {
        if (teamId == null || teamId <= 0) {
            throw new IllegalArgumentException("ID-ul echipei trebuie să fie pozitiv.");
        }
        String trimmedContent = content == null ? "" : content.trim();
        if (trimmedContent.isEmpty()) {
            throw new IllegalArgumentException("Mesajul nu poate fi gol.");
        }
        if (trimmedContent.length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException("Mesajul poate avea cel mult " + MAX_CONTENT_LENGTH + " de caractere.");
        }
        String safeName = (senderName == null || senderName.isBlank()) ? "Anonim" : senderName.trim();
        UserRole safeRole = senderRole != null ? senderRole : UserRole.PLAYER;

        ChatMessageResponse message = new ChatMessageResponse(
                UUID.randomUUID(),
                teamId,
                senderId,
                safeName,
                safeRole,
                trimmedContent,
                Instant.now()
        );

        TeamMessageBuffer buffer = messagesByTeam.computeIfAbsent(teamId, ignored -> new TeamMessageBuffer());
        buffer.append(message);
        return message;
    }

    /** Returns up to {@code limit} most recent messages in chronological order (oldest to newest). */
    public List<ChatMessageResponse> recentMessages(Long teamId, int limit) {
        TeamMessageBuffer buffer = messagesByTeam.get(teamId);
        if (buffer == null) {
            return List.of();
        }
        int boundedLimit = Math.max(1, Math.min(limit, MAX_MESSAGES_PER_TEAM));
        return buffer.snapshot(boundedLimit);
    }

    private static final class TeamMessageBuffer {
        private final Deque<ChatMessageResponse> messages = new ArrayDeque<>(MAX_MESSAGES_PER_TEAM + 1);

        synchronized void append(ChatMessageResponse message) {
            messages.addLast(message);
            if (messages.size() > MAX_MESSAGES_PER_TEAM) {
                messages.removeFirst();
            }
        }

        synchronized List<ChatMessageResponse> snapshot(int limit) {
            List<ChatMessageResponse> copy = List.copyOf(messages);
            if (copy.size() <= limit) {
                return copy;
            }
            return copy.subList(copy.size() - limit, copy.size());
        }
    }
}
