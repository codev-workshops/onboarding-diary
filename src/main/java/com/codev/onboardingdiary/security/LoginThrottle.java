package com.codev.onboardingdiary.security;

import com.codev.onboardingdiary.config.AppProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * In-memory login throttling keyed on (username, client IP) plus a coarser per-IP limit.
 * Accounts themselves are never locked, so strangers cannot lock a legitimate user out.
 */
@Component
public class LoginThrottle {

    private final AppProperties.LoginThrottle config;
    private final Clock clock;
    private final Map<String, PairState> pairs = new ConcurrentHashMap<>();
    private final Map<String, Deque<Instant>> ipFailures = new ConcurrentHashMap<>();
    private static final Duration PAIR_RETENTION = Duration.ofHours(24);
    private volatile Instant nextSweep = Instant.MIN;

    public LoginThrottle(AppProperties props, Clock clock) {
        this.config = props.loginThrottle();
        this.clock = clock;
    }

    public boolean isBlocked(String username, String ip) {
        Instant now = clock.instant();
        PairState state = pairs.get(key(username, ip));
        if (state != null && state.blockedUntil != null && now.isBefore(state.blockedUntil)) {
            return true;
        }
        boolean[] blocked = {false};
        ipFailures.computeIfPresent(ip, (k, failures) -> {
            prune(failures, now);
            blocked[0] = failures.size() >= config.maxFailuresPerIp();
            return failures.isEmpty() ? null : failures;
        });
        return blocked[0];
    }

    public void recordFailure(String username, String ip) {
        Instant now = clock.instant();
        sweepIfDue(now);
        pairs.compute(key(username, ip), (k, state) -> {
            PairState s = state == null || state.isExpired(now, pairTtl()) ? new PairState() : state;
            s.failures++;
            s.lastFailure = now;
            if (s.failures >= config.maxFailuresPerUserIp()) {
                s.blockedUntil = now.plus(Duration.ofMinutes(config.userIpBlockMinutes()));
            }
            return s;
        });
        ipFailures.compute(ip, (k, failures) -> {
            Deque<Instant> d = failures == null ? new ArrayDeque<>() : failures;
            prune(d, now);
            d.addLast(now);
            return d;
        });
    }

    public void recordSuccess(String username, String ip) {
        pairs.remove(key(username, ip));
    }

    /** Number of (username, IP) and IP entries currently held in memory. */
    public int trackedKeys() {
        return pairs.size() + ipFailures.size();
    }

    private void sweepIfDue(Instant now) {
        if (now.isBefore(nextSweep)) {
            return;
        }
        nextSweep = now.plus(Duration.ofMinutes(1));
        Duration ttl = pairTtl();
        for (String key : pairs.keySet()) {
            pairs.computeIfPresent(key, (k, state) -> state.isExpired(now, ttl) ? null : state);
        }
        for (String ip : ipFailures.keySet()) {
            ipFailures.computeIfPresent(ip, (k, failures) -> {
                prune(failures, now);
                return failures.isEmpty() ? null : failures;
            });
        }
    }

    /** Unblocked pairs keep their failure count for a day, so pausing between attempts does not reset it. */
    private static Duration pairTtl() {
        return PAIR_RETENTION;
    }

    public void reset() {
        pairs.clear();
        ipFailures.clear();
    }

    private void prune(Deque<Instant> failures, Instant now) {
        Instant cutoff = now.minus(Duration.ofMinutes(config.ipWindowMinutes()));
        while (!failures.isEmpty() && failures.peekFirst().isBefore(cutoff)) {
            failures.removeFirst();
        }
    }

    private static String key(String username, String ip) {
        return (username == null ? "" : username.trim().toLowerCase(Locale.ROOT)) + "|" + ip;
    }

    private static final class PairState {
        private int failures;
        private Instant lastFailure;
        private Instant blockedUntil;

        /** A pair is forgotten once its block has ended, or a day after its last failure. */
        private boolean isExpired(Instant now, Duration ttl) {
            if (blockedUntil != null) {
                return !now.isBefore(blockedUntil);
            }
            return lastFailure != null && !now.isBefore(lastFailure.plus(ttl));
        }
    }
}
