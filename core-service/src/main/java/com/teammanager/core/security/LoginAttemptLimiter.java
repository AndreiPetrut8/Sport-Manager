package com.teammanager.core.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.teammanager.core.common.ApiException;
import org.springframework.http.HttpStatus;

/**
 * Brute-force protection for login. Called concurrently by many HTTP worker threads, so every state change
 * is a single atomic {@link ConcurrentHashMap#compute} on the per-email entry (no check-then-act races).
 * After {@code maxFailures} failures within {@code window} the key is locked for {@code lockout}.
 */
@Component
public class LoginAttemptLimiter {

    private static final int PURGE_THRESHOLD = 10_000;

    private record State(int failures, Instant windowStart, Instant lockedUntil) {
    }

    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();
    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final Duration lockout;

    public LoginAttemptLimiter(Clock clock,
                               @Value("${app.security.max-login-failures:5}") int maxFailures,
                               @Value("${app.security.lockout-minutes:15}") long lockoutMinutes) {
        this.clock = clock;
        this.maxFailures = maxFailures;
        this.window = Duration.ofMinutes(lockoutMinutes);
        this.lockout = Duration.ofMinutes(lockoutMinutes);
    }

    /** Throws 429 if the key is currently locked. */
    public void assertNotLocked(String key) {
        State state = states.get(key);
        Instant now = clock.instant();
        if (state != null && state.lockedUntil() != null && state.lockedUntil().isAfter(now)) {
            long retryAfter = Duration.between(now, state.lockedUntil()).toSeconds() + 1;
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_LOGIN_ATTEMPTS",
                    "Prea multe încercări eșuate. Reîncearcă peste " + retryAfter + " secunde.");
        }
    }

    public void recordFailure(String key) {
        Instant now = clock.instant();
        states.compute(key, (k, current) -> {
            if (current == null || current.windowStart().plus(window).isBefore(now)) {
                return new State(1, now, null);
            }
            int failures = current.failures() + 1;
            Instant lockedUntil = failures >= maxFailures ? now.plus(lockout) : current.lockedUntil();
            return new State(failures, current.windowStart(), lockedUntil);
        });
        if (states.size() > PURGE_THRESHOLD) {
            purgeExpired(now);
        }
    }

    public void reset(String key) {
        states.remove(key);
    }

    private void purgeExpired(Instant now) {
        states.entrySet().removeIf(e -> {
            State s = e.getValue();
            boolean lockExpired = s.lockedUntil() == null || s.lockedUntil().isBefore(now);
            return lockExpired && s.windowStart().plus(window).isBefore(now);
        });
    }
}
