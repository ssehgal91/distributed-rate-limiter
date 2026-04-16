package io.ratelimiter.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class RateLimiterMetrics {

    private final MeterRegistry meterRegistry;

    public void recordRequest(String clientId, String tier, boolean allowed) {
        Counter.builder("rate_limiter_requests_total")
                .description("Total rate limiter evaluations")
                .tags(Tags.of("tier", tier, "allowed", String.valueOf(allowed)))
                .register(meterRegistry)
                .increment();
    }

    public void recordThrottled(String clientId, String tier) {
        Counter.builder("rate_limiter_throttled_total")
                .description("Total throttled (429) responses")
                .tags(Tags.of("tier", tier))
                .register(meterRegistry)
                .increment();
    }
}
