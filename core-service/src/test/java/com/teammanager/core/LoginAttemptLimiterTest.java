package com.teammanager.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.teammanager.core.common.ApiException;
import com.teammanager.core.security.LoginAttemptLimiter;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class LoginAttemptLimiterTest {

    /** Clock whose time the test can move forward. */
    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-01-01T00:00:00Z"));

        void advance(Duration d) {
            now.updateAndGet(i -> i.plus(d));
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    @Test
    void locksAfterMaxFailuresAndUnlocksWhenTheLockoutExpires() {
        MutableClock clock = new MutableClock();
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock, 3, 10);

        limiter.recordFailure("a@x.dev");
        limiter.recordFailure("a@x.dev");
        assertThatCode(() -> limiter.assertNotLocked("a@x.dev")).doesNotThrowAnyException();

        limiter.recordFailure("a@x.dev");
        assertThatThrownBy(() -> limiter.assertNotLocked("a@x.dev")).isInstanceOf(ApiException.class);
        assertThatCode(() -> limiter.assertNotLocked("other@x.dev")).doesNotThrowAnyException();

        clock.advance(Duration.ofMinutes(11));
        assertThatCode(() -> limiter.assertNotLocked("a@x.dev")).doesNotThrowAnyException();
    }

    @Test
    void successfulLoginResetsTheFailureCounter() {
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(new MutableClock(), 3, 10);
        limiter.recordFailure("a@x.dev");
        limiter.recordFailure("a@x.dev");
        limiter.reset("a@x.dev");
        limiter.recordFailure("a@x.dev");
        limiter.recordFailure("a@x.dev");
        assertThatCode(() -> limiter.assertNotLocked("a@x.dev")).doesNotThrowAnyException();
    }

    @Test
    void concurrentFailuresAreNeverLost() throws Exception {
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(new MutableClock(), 50, 10);
        ExecutorService pool = Executors.newFixedThreadPool(16);
        try {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                tasks.add(() -> {
                    limiter.recordFailure("race@x.dev");
                    return null;
                });
            }
            for (Future<Void> f : pool.invokeAll(tasks)) {
                f.get();
            }
            // exactly 50 failures recorded atomically => locked; a lost update would leave it unlocked
            assertThatThrownBy(() -> limiter.assertNotLocked("race@x.dev")).isInstanceOf(ApiException.class);
        } finally {
            pool.shutdownNow();
        }
        assertThat(true).isTrue();
    }
}
