package io.ratelimiter.model;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RateLimitResult {
    private boolean allowed;
    private long currentCount;
    private long remainingRequests;
    private long resetAfterMs;
    private String clientId;
    private String tier;
}
