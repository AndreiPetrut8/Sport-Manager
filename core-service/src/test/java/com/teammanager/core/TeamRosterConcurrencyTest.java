package com.teammanager.core;

import static org.assertj.core.api.Assertions.assertThat;

import com.teammanager.contracts.domain.SportCode;
import com.teammanager.contracts.domain.UserRole;
import com.teammanager.core.common.ApiException;
import com.teammanager.core.domain.UserAccount;
import com.teammanager.core.dto.TeamDtos.AddPlayerRequest;
import com.teammanager.core.dto.TeamDtos.CreateTeamRequest;
import com.teammanager.core.repository.PlayerRepository;
import com.teammanager.core.repository.UserAccountRepository;
import com.teammanager.core.service.TeamService;
import java.util.ArrayList;
import java.util.List;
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
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Many threads add players to the same team at once. Whatever the interleaving (and whichever database),
 * the roster must never exceed the sport's maximum and every rejected call must fail in an expected,
 * controlled way (ROSTER_FULL or an optimistic-locking conflict) - never with corrupted data.
 */
@SpringBootTest
class TeamRosterConcurrencyTest {

    private static final String DB_URL = TestSupport.freshSqliteUrl();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        TestSupport.register(registry, DB_URL);
    }

    @Autowired
    private TeamService teamService;

    @Autowired
    private UserAccountRepository users;

    @Autowired
    private PlayerRepository players;

    @Test
    void rosterNeverExceedsSportMaximumUnderConcurrentAdds() throws Exception {
        UserAccount manager = users.save(new UserAccount(
                "mgr-" + UUID.randomUUID() + "@test.dev", "{noop}x", "Coach", UserRole.MANAGER));
        long teamId = teamService.createTeam(manager.getId(),
                new CreateTeamRequest("Concurrent " + UUID.randomUUID(), SportCode.VOLLEYBALL)).id();
        int max = SportCode.VOLLEYBALL.defaultMaxRosterSize();

        int attempts = max * 2;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger added = new AtomicInteger();
        AtomicInteger rejectedExpected = new AtomicInteger();
        List<Throwable> unexpected = new ArrayList<>();
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                String email = "p" + i + "-" + UUID.randomUUID() + "@test.dev";
                tasks.add(() -> {
                    start.await();
                    try {
                        teamService.addPlayer(manager.getId(), teamId, new AddPlayerRequest(email, "Player"));
                        added.incrementAndGet();
                    } catch (OptimisticLockingFailureException e) {
                        rejectedExpected.incrementAndGet();
                    } catch (ApiException e) {
                        if ("ROSTER_FULL".equals(e.code()) || "CONCURRENT_MODIFICATION".equals(e.code())) {
                            rejectedExpected.incrementAndGet();
                        } else {
                            synchronized (unexpected) {
                                unexpected.add(e);
                            }
                        }
                    } catch (Throwable t) {
                        synchronized (unexpected) {
                            unexpected.add(t);
                        }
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
        } finally {
            pool.shutdownNow();
        }

        assertThat(unexpected).isEmpty();
        assertThat(added.get() + rejectedExpected.get()).isEqualTo(attempts);
        assertThat(players.countByTeamId(teamId)).isEqualTo(added.get()).isLessThanOrEqualTo(max);
    }
}
