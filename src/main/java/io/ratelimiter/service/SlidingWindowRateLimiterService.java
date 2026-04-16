package io.ratelimiter.service;

import io.ratelimiter.config.RateLimiterProperties;
import io.ratelimiter.model.RateLimitResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class SlidingWindowRateLimiterService {

    private final RedisTemplate<String, String> redisTemplate;
    private final DefaultRedisScript<List> slidingWindowScript;
    private final RateLimiterProperties properties;

    public RateLimitResult isAllowed(String clientId, String tier) {
        RateLimiterProperties.TierConfig config = getTierConfig(tier);
        int limit         = config.getLimit();
        int windowSeconds = config.getWindowSeconds();
        long windowMs     = (long) windowSeconds * 1000;

        String key       = String.format("rl:%s:%d", clientId, windowSeconds);
        long   now       = System.currentTimeMillis();
        String requestId = UUID.randomUUID().toString();

        try {
            @SuppressWarnings("unchecked")
            List<Long> result = redisTemplate.execute(
                    slidingWindowScript,
                    Collections.singletonList(key),
                    String.valueOf(now),
                    String.valueOf(windowMs),
                    String.valueOf(limit),
                    requestId
            );

            if (result == null || result.size() < 4) {
                log.error("Unexpected Lua script result for key={}", key);
                return failOpen(clientId, tier, limit, windowMs);
            }

            boolean allowed   = result.get(0) == 1L;
            long currentCount = result.get(1);
            long remaining    = result.get(2);
            long resetAfterMs = result.get(3);

            log.debug("RateLimit: clientId={} tier={} allowed={} count={}/{} resetAfterMs={}",
                    clientId, tier, allowed, currentCount, limit, resetAfterMs);

            return RateLimitResult.builder()
                    .allowed(allowed).clientId(clientId).tier(tier)
                    .currentCount(currentCount).remainingRequests(remaining)
                    .resetAfterMs(resetAfterMs).build();

        } catch (Exception e) {
            log.error("Redis error for clientId={}: {}", clientId, e.getMessage());
            return failOpen(clientId, tier, limit, windowMs);
        }
    }

    // Fail open — allow requests when Redis is unavailable to prevent full outage
    private RateLimitResult failOpen(String clientId, String tier, int limit, long windowMs) {
        return RateLimitResult.builder()
                .allowed(true).clientId(clientId).tier(tier)
                .currentCount(0).remainingRequests(limit).resetAfterMs(windowMs)
                .build();
    }

    private RateLimiterProperties.TierConfig getTierConfig(String tier) {
        if (properties.getTiers() != null && properties.getTiers().containsKey(tier)) {
            return properties.getTiers().get(tier);
        }
        RateLimiterProperties.TierConfig defaultConfig = new RateLimiterProperties.TierConfig();
        defaultConfig.setLimit(properties.getDefaultLimit());
        defaultConfig.setWindowSeconds(properties.getDefaultWindowSeconds());
        return defaultConfig;
    }
}
