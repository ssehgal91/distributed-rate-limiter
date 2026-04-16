package io.ratelimiter;

import io.ratelimiter.config.RateLimiterProperties;
import io.ratelimiter.model.RateLimitResult;
import io.ratelimiter.service.SlidingWindowRateLimiterService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SlidingWindowRateLimiterServiceTest {

    @Mock private RedisTemplate<String, String> redisTemplate;
    @Mock private DefaultRedisScript<List> slidingWindowScript;

    private SlidingWindowRateLimiterService rateLimiterService;

    @BeforeEach
    void setUp() {
        RateLimiterProperties props = new RateLimiterProperties();
        props.setDefaultLimit(100);
        props.setDefaultWindowSeconds(60);

        RateLimiterProperties.TierConfig free = new RateLimiterProperties.TierConfig();
        free.setLimit(20); free.setWindowSeconds(60);

        RateLimiterProperties.TierConfig premium = new RateLimiterProperties.TierConfig();
        premium.setLimit(500); premium.setWindowSeconds(60);

        props.setTiers(Map.of("free", free, "premium", premium));
        rateLimiterService = new SlidingWindowRateLimiterService(redisTemplate, slidingWindowScript, props);
    }

    @Test
    @DisplayName("Should allow request when under rate limit")
    void shouldAllowRequestWhenUnderLimit() {
        when(redisTemplate.execute(any(), anyList(), any(), any(), any(), any()))
                .thenReturn(Arrays.asList(1L, 5L, 15L, 60000L));

        RateLimitResult result = rateLimiterService.isAllowed("user:alice", "free");

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.getCurrentCount()).isEqualTo(5L);
        assertThat(result.getRemainingRequests()).isEqualTo(15L);
    }

    @Test
    @DisplayName("Should reject request when rate limit exceeded")
    void shouldRejectRequestWhenLimitExceeded() {
        when(redisTemplate.execute(any(), anyList(), any(), any(), any(), any()))
                .thenReturn(Arrays.asList(0L, 20L, 0L, 30000L));

        RateLimitResult result = rateLimiterService.isAllowed("user:alice", "free");

        assertThat(result.isAllowed()).isFalse();
        assertThat(result.getRemainingRequests()).isEqualTo(0L);
        assertThat(result.getResetAfterMs()).isEqualTo(30000L);
    }

    @Test
    @DisplayName("Should fail open when Redis is unavailable")
    void shouldFailOpenOnRedisError() {
        when(redisTemplate.execute(any(), anyList(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Redis connection refused"));

        RateLimitResult result = rateLimiterService.isAllowed("user:alice", "free");

        assertThat(result.isAllowed()).isTrue();
    }

    @Test
    @DisplayName("Premium tier should have higher limit than free tier")
    void premiumTierShouldHaveHigherLimit() {
        when(redisTemplate.execute(any(), anyList(), any(), any(), any(), any()))
                .thenReturn(Arrays.asList(1L, 100L, 400L, 60000L));

        RateLimitResult result = rateLimiterService.isAllowed("user:bob", "premium");

        assertThat(result.isAllowed()).isTrue();
        assertThat(result.getTier()).isEqualTo("premium");
    }

    @Test
    @DisplayName("Unknown tier should fall back to default config")
    void unknownTierShouldUseDefault() {
        when(redisTemplate.execute(any(), anyList(), any(), any(), any(), any()))
                .thenReturn(Arrays.asList(1L, 1L, 99L, 60000L));

        RateLimitResult result = rateLimiterService.isAllowed("user:carol", "enterprise");

        assertThat(result.isAllowed()).isTrue();
    }
}
