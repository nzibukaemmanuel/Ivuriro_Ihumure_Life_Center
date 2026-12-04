package com.clinic.cms.common.security;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * In-memory token-bucket limiter keyed by a string (endpoint + client IP). The map is a bounded LRU
 * so a flood of distinct IPs cannot exhaust memory. State is per instance: with several backend
 * instances behind a load balancer, move the buckets to a shared store.
 */
public class RateLimiter {

    private static final int MAX_KEYS = 10_000;

    private final int permitsPerMinute;
    private final Map<String, Bucket> buckets = Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Bucket> eldest) {
                    return size() > MAX_KEYS;
                }
            });

    public RateLimiter(int permitsPerMinute) {
        this.permitsPerMinute = permitsPerMinute;
    }

    /** @return 0 if allowed, otherwise the whole seconds the caller should wait. */
    public long tryAcquire(String key) {
        Bucket bucket = buckets.computeIfAbsent(key, k -> Bucket.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(permitsPerMinute)
                        .refillGreedy(permitsPerMinute, Duration.ofMinutes(1))
                        .build())
                .build());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (probe.isConsumed()) {
            return 0;
        }
        return Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds());
    }
}
