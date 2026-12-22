package com.studenthub.student_info_service.config;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window limiter kept in memory: per key, the times of the requests inside the window.
 * Fine for one instance; with several instances behind a load balancer use a shared RateLimiter instead.
 */
@Component
public class InMemoryRateLimiter implements RateLimiter {

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    @Override
    public long tryAcquire(String key, int limit, Duration window) {
        long now = System.currentTimeMillis(), windowMs = window.toMillis();
        Deque<Long> q = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() <= now - windowMs) q.pollFirst();
            if (q.size() >= limit) {
                return Math.max(1, (q.peekFirst() + windowMs - now + 999) / 1000);
            }
            q.addLast(now);
        }
        if (hits.size() > 10_000) hits.entrySet().removeIf(e -> { synchronized (e.getValue()) { return e.getValue().isEmpty(); } });
        return 0;
    }
}
