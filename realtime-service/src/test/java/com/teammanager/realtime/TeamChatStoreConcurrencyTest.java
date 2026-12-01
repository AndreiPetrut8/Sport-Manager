package com.teammanager.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.teammanager.contracts.domain.UserRole;
import com.teammanager.realtime.dto.ChatDtos.ChatMessageResponse;
import com.teammanager.realtime.state.TeamChatStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class TeamChatStoreConcurrencyTest {

    @Test
    void handlesConcurrentMessagesAndRespectsPerTeamLimit() throws Exception {
        TeamChatStore store = new TeamChatStore();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        int totalMessages = TeamChatStore.MAX_MESSAGES_PER_TEAM + 60;
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < totalMessages; i++) {
                int idx = i;
                tasks.add(() -> {
                    start.await();
                    store.appendMessage(15L, (long) idx, "User " + idx,
                            idx % 2 == 0 ? UserRole.MANAGER : UserRole.PLAYER,
                            "Mesaj #" + idx);
                    store.recentMessages(15L, 20);
                    return null;
                });
            }
            List<Future<Void>> futures = new ArrayList<>();
            for (Callable<Void> task : tasks) {
                futures.add(pool.submit(task));
            }
            start.countDown();
            for (Future<Void> f : futures) {
                f.get();
            }

            List<ChatMessageResponse> all = store.recentMessages(15L, TeamChatStore.MAX_MESSAGES_PER_TEAM);
            assertThat(all).hasSize(TeamChatStore.MAX_MESSAGES_PER_TEAM);
            assertThat(store.recentMessages(15L, 10)).hasSize(10);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void rejectsBlankOrOversizedMessagesAndPreservesDefaults() {
        TeamChatStore store = new TeamChatStore();

        assertThatThrownBy(() -> store.appendMessage(1L, null, "Coach", UserRole.MANAGER, "   "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> store.appendMessage(1L, null, "Coach", UserRole.MANAGER,
                "x".repeat(TeamChatStore.MAX_CONTENT_LENGTH + 1)))
                .isInstanceOf(IllegalArgumentException.class);

        ChatMessageResponse first = store.appendMessage(2L, null, "  ", null, "  Salut echipa! ");
        assertThat(first.senderName()).isEqualTo("Anonim");
        assertThat(first.senderRole()).isEqualTo(UserRole.PLAYER);
        assertThat(first.content()).isEqualTo("Salut echipa!");
    }
}
