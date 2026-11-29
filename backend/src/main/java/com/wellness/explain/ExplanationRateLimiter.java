package com.wellness.explain;

import com.wellness.web.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Sliding-window limit per user: every AI call costs money and time, so one person cannot make unlimited calls.
 * Honest limits: it lives in memory, so it resets when the app restarts and is NOT shared between several instances
 * (a real deployment would use a shared store such as Redis, or an API gateway).
 */
@Component
public class ExplanationRateLimiter {

    static final int MAX_CALLS = 5;
    static final Duration WINDOW = Duration.ofHours(1);

    private final Clock clock;
    private final ConcurrentHashMap<Long, Deque<Instant>> calls = new ConcurrentHashMap<>();

    public ExplanationRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Records a call, or throws if the user has used up the window. */
    public void acquire(Long userId) {
        Instant now = clock.instant();
        Deque<Instant> history = calls.computeIfAbsent(userId, id -> new ArrayDeque<>());
        synchronized (history) { // a Deque is not thread-safe; one lock per user keeps users independent
            while (!history.isEmpty() && history.peekFirst().isBefore(now.minus(WINDOW))) {
                history.pollFirst();
            }
            if (history.size() >= MAX_CALLS) {
                throw new TooManyRequestsException("You can ask for at most " + MAX_CALLS + " explanations per hour. Try again later.");
            }
            history.addLast(now);
        }
    }
}
