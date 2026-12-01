package com.teammanager.realtime.state;

import static org.assertj.core.api.Assertions.assertThat;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.realtime.security.RealtimeUserPrincipal;
import com.teammanager.realtime.state.TeamPresenceTracker.OnlineMember;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class TeamPresenceTrackerTest {

    @Test
    void tracksMultiChannelAndMultiTabPresenceAccurately() {
        TeamPresenceTracker tracker = new TeamPresenceTracker();
        RealtimeUserPrincipal player = new RealtimeUserPrincipal(20L, "p@test.dev", "Ion Popescu", UserRole.PLAYER, "t1");
        RealtimeUserPrincipal manager = new RealtimeUserPrincipal(10L, "m@test.dev", "Antrenor", UserRole.MANAGER, "t2");

        // Same session subscribes to alerts and chat -> user becomes online only once
        assertThat(tracker.registerSubscription("sess-1", "sub-a", 5L, player)).isTrue();
        assertThat(tracker.registerSubscription("sess-1", "sub-b", 5L, player)).isFalse();
        assertThat(tracker.registerSubscription("sess-2", "sub-a", 5L, manager)).isTrue();

        // Second tab for same player
        assertThat(tracker.registerSubscription("sess-3", "sub-a", 5L, player)).isFalse();

        assertThat(tracker.onlineMembers(5L))
                .extracting(OnlineMember::userId)
                .containsExactly(10L, 20L);

        // Disconnecting first tab keeps player online via sess-3
        assertThat(tracker.disconnectSession("sess-1")).isEmpty();
        assertThat(tracker.onlineMembers(5L)).hasSize(2);

        // Unsubscribing last subscription removes player cleanly
        assertThat(tracker.unregisterSubscription("sess-3", "sub-a")).isEqualTo(5L);
        assertThat(tracker.onlineMembers(5L))
                .extracting(OnlineMember::userId)
                .containsExactly(10L);

        // Disconnecting manager empties the room
        assertThat(tracker.disconnectSession("sess-2")).containsExactly(5L);
        assertThat(tracker.onlineMembers(5L)).isEmpty();
    }

    @Test
    void handlesConcurrentSubscribeAndDisconnectSafely() throws Exception {
        TeamPresenceTracker tracker = new TeamPresenceTracker();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 60; i++) {
                int idx = i;
                tasks.add(() -> {
                    RealtimeUserPrincipal user = new RealtimeUserPrincipal(
                            (long) (idx % 10 + 1), "u" + idx + "@test.dev", "User " + idx, UserRole.PLAYER, "tok");
                    String sessionId = "s-" + idx;
                    tracker.registerSubscription(sessionId, "sub-1", 1L, user);
                    tracker.onlineMembers(1L);
                    tracker.disconnectSession(sessionId);
                    return null;
                });
            }
            for (Future<Void> f : pool.invokeAll(tasks)) {
                f.get();
            }
            assertThat(tracker.onlineMembers(1L)).isEmpty();
        } finally {
            pool.shutdownNow();
        }
    }
}
