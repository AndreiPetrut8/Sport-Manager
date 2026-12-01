package com.teammanager.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.teammanager.realtime.state.TeamRealtimeProjectionStore;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class RealtimeProjectionConcurrencyTest {

    @Autowired
    private TeamRealtimeProjectionStore projectionStore;

    @Test
    void handlesConcurrentEventWritesAndBoundedSnapshotsSafely() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 80; i++) {
                int idx = i;
                tasks.add(() -> {
                    projectionStore.appendAlert(1L, "ROSTER_UPDATED", "Event #" + idx, Instant.now());
                    projectionStore.recentAlerts(1L);
                    return null;
                });
            }
            for (Future<Void> f : pool.invokeAll(tasks)) {
                f.get();
            }
            assertThat(projectionStore.recentAlerts(1L)).hasSizeLessThanOrEqualTo(50).isNotEmpty();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void deduplicatesSameEventIdUnderConcurrentDelivery() throws Exception {
        UUID duplicateId = UUID.randomUUID();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger accepted = new AtomicInteger();
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 24; i++) {
                tasks.add(() -> {
                    start.await();
                    if (projectionStore.recordEvent(duplicateId, 99L, "TACTIC_PUBLISHED", "Duplicate test",
                            Map.of("tacticId", 1L), Instant.now()).isPresent()) {
                        accepted.incrementAndGet();
                    }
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
            assertThat(accepted.get()).isEqualTo(1);
            assertThat(projectionStore.recentAlerts(99L)).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }
}
