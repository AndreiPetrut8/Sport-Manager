package com.teammanager.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.teammanager.contracts.domain.PlayerStatus;
import com.teammanager.contracts.domain.UserRole;
import com.teammanager.contracts.events.RosterUpdatedEvent;
import com.teammanager.realtime.dto.ChatDtos.ChatMessageRequest;
import com.teammanager.realtime.dto.ChatDtos.ChatMessageResponse;
import com.teammanager.realtime.messaging.DomainEventsListener;
import com.teammanager.realtime.security.TeamAccessVerifier;
import com.teammanager.realtime.state.TeamPresenceTracker;
import com.teammanager.realtime.state.TeamPresenceTracker.OnlineMember;
import com.teammanager.realtime.state.TeamRealtimeProjectionStore.TeamAlertSnapshot;
import java.lang.reflect.Type;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WebSocketChatIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private SecretKey jwtSecretKey;

    @Autowired
    private TeamPresenceTracker presenceTracker;

    @Autowired
    private DomainEventsListener domainEventsListener;

    @MockitoBean
    private TeamAccessVerifier teamAccessVerifier;

    @BeforeEach
    void setupTeamAccess() {
        when(teamAccessVerifier.hasTeamAccess(argThat(u -> u != null && Long.valueOf(10L).equals(u.userId())), eq(42L)))
                .thenReturn(true);
        when(teamAccessVerifier.hasTeamAccess(argThat(u -> u != null && Long.valueOf(20L).equals(u.userId())), eq(42L)))
                .thenReturn(true);
        when(teamAccessVerifier.hasTeamAccess(argThat(u -> u != null), eq(99L)))
                .thenReturn(false);
    }

    @Test
    void rejectsUnauthenticatedStompConnect() {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new JacksonJsonMessageConverter());
        try {
            assertThatThrownBy(() -> client.connectAsync(
                    "ws://localhost:" + port + "/ws",
                    new StompSessionHandlerAdapter() {}).get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(Throwable.class);
        } finally {
            client.stop();
        }
    }

    @Test
    void rejectsSubscribingToForeignTeam() throws Exception {
        String playerToken = JwtTestTokens.sign(jwtSecretKey, 20L, "player@test.dev", "Ion Popescu", UserRole.PLAYER);
        WebSocketStompClient playerClient = new WebSocketStompClient(new StandardWebSocketClient());
        playerClient.setMessageConverter(new JacksonJsonMessageConverter());

        CompletableFuture<String> stompError = new CompletableFuture<>();
        StompSession playerSession = connectWithJwt(playerClient, "ws://localhost:" + port + "/ws", playerToken, stompError);
        try {
            playerSession.subscribe("/topic/teams/99/chat", singleMessageHandler(new CompletableFuture<>()));
            String errorMessage = stompError.get(5, TimeUnit.SECONDS);
            assertThat(errorMessage).isNotBlank();
        } finally {
            safeDisconnect(playerSession);
            playerClient.stop();
        }
    }

    @Test
    void authenticatedManagerAndPlayerExchangeMessagesAndTrackLivePresence() throws Exception {
        String managerToken = JwtTestTokens.sign(jwtSecretKey, 10L, "coach@test.dev", "Antrenor Alex", UserRole.MANAGER);
        String playerToken = JwtTestTokens.sign(jwtSecretKey, 20L, "player@test.dev", "Ion Popescu", UserRole.PLAYER);

        WebSocketStompClient managerClient = new WebSocketStompClient(new StandardWebSocketClient());
        managerClient.setMessageConverter(new JacksonJsonMessageConverter());

        WebSocketStompClient playerClient = new WebSocketStompClient(new StandardWebSocketClient());
        playerClient.setMessageConverter(new JacksonJsonMessageConverter());

        String wsUrl = "ws://localhost:" + port + "/ws";
        StompSession managerSession = connectWithJwt(managerClient, wsUrl, managerToken, new CompletableFuture<>());
        StompSession playerSession = connectWithJwt(playerClient, wsUrl, playerToken, new CompletableFuture<>());

        try {
            CompletableFuture<ChatMessageResponse> managerReceived = new CompletableFuture<>();
            CompletableFuture<ChatMessageResponse> playerReceived = new CompletableFuture<>();
            BlockingQueue<List<OnlineMember>> presenceUpdates = new LinkedBlockingQueue<>();

            managerSession.subscribe("/topic/teams/42/presence", new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders headers) {
                    return OnlineMember[].class;
                }

                @Override
                public void handleFrame(StompHeaders headers, Object payload) {
                    presenceUpdates.add(List.of((OnlineMember[]) payload));
                }
            });
            managerSession.subscribe("/topic/teams/42/chat", singleMessageHandler(managerReceived));
            playerSession.subscribe("/topic/teams/42/chat", singleMessageHandler(playerReceived));

            // Wait until both users are reported online before draining the queue for the disconnect check
            List<OnlineMember> bothOnline = awaitPresence(presenceUpdates, list -> list.size() == 2);
            assertThat(bothOnline)
                    .extracting(OnlineMember::userId)
                    .containsExactlyInAnyOrder(10L, 20L);

            managerSession.send("/app/teams/42/chat",
                    new ChatMessageRequest("Azi exersam presingul 4-3-3!"));

            ChatMessageResponse msgOnManager = managerReceived.get(5, TimeUnit.SECONDS);
            ChatMessageResponse msgOnPlayer = playerReceived.get(5, TimeUnit.SECONDS);

            assertThat(msgOnPlayer.teamId()).isEqualTo(42L);
            assertThat(msgOnPlayer.senderId()).isEqualTo(10L);
            assertThat(msgOnPlayer.senderName()).isEqualTo("Antrenor Alex");
            assertThat(msgOnPlayer.senderRole()).isEqualTo(UserRole.MANAGER);
            assertThat(msgOnPlayer.content()).isEqualTo("Azi exersam presingul 4-3-3!");
            assertThat(msgOnManager.messageId()).isEqualTo(msgOnPlayer.messageId());

            CompletableFuture<TeamAlertSnapshot> alertReceived = new CompletableFuture<>();
            playerSession.subscribe("/topic/teams/42/alerts", new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders headers) {
                    return TeamAlertSnapshot.class;
                }

                @Override
                public void handleFrame(StompHeaders headers, Object payload) {
                    alertReceived.complete((TeamAlertSnapshot) payload);
                }
            });
            Thread.sleep(150);
            domainEventsListener.onRosterUpdated(new RosterUpdatedEvent(
                    UUID.randomUUID(), 42L, "FC Test", 77L, PlayerStatus.AVAILABLE, "PLAYER_ADDED", Instant.now()));
            TeamAlertSnapshot liveAlert = alertReceived.get(5, TimeUnit.SECONDS);
            assertThat(liveAlert.type()).isEqualTo("ROSTER_UPDATED");
            assertThat(liveAlert.teamId()).isEqualTo(42L);

            presenceUpdates.clear();
            playerSession.disconnect();

            List<OnlineMember> afterDisconnect = awaitPresence(
                    presenceUpdates, list -> list.size() == 1 && list.get(0).userId().equals(10L));
            assertThat(afterDisconnect).hasSize(1);
            assertThat(presenceTracker.onlineMembers(42L))
                    .extracting(OnlineMember::userId)
                    .containsExactly(10L);
        } finally {
            safeDisconnect(managerSession);
            safeDisconnect(playerSession);
            managerClient.stop();
            playerClient.stop();
        }
    }

    private static void safeDisconnect(StompSession session) {
        if (session != null && session.isConnected()) {
            try {
                session.disconnect();
            } catch (RuntimeException ignored) {
                // Server may have already closed the socket (e.g. after sending STOMP ERROR)
            }
        }
    }

    private static List<OnlineMember> awaitPresence(
            BlockingQueue<List<OnlineMember>> queue,
            java.util.function.Predicate<List<OnlineMember>> condition) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < deadline) {
            List<OnlineMember> poll = queue.poll(500, TimeUnit.MILLISECONDS);
            if (poll != null && condition.test(poll)) {
                return poll;
            }
        }
        throw new AssertionError("Timed out waiting for expected presence update");
    }

    private static StompSession connectWithJwt(WebSocketStompClient client, String wsUrl, String token,
                                               CompletableFuture<String> errorSink) throws Exception {
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + token);
        return client.connectAsync(wsUrl, new WebSocketHttpHeaders(), connectHeaders, new StompSessionHandlerAdapter() {
            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                if (headers != null && headers.getFirst("message") != null) {
                    errorSink.complete(headers.getFirst("message"));
                }
            }

            @Override
            public void handleException(StompSession session, StompCommand command, StompHeaders headers,
                                        byte[] payload, Throwable exception) {
                errorSink.complete(exception.getMessage());
            }
        }).get(5, TimeUnit.SECONDS);
    }

    private static StompFrameHandler singleMessageHandler(CompletableFuture<ChatMessageResponse> target) {
        return new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return ChatMessageResponse.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                target.complete((ChatMessageResponse) payload);
            }
        };
    }
}
