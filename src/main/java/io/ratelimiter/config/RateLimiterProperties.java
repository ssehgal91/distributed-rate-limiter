package io.ratelimiter.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import java.util.Map;

@Data
@ConfigurationProperties(prefix = "rate-limiter")
public class RateLimiterProperties {
    private int defaultLimit = 100;
    private int defaultWindowSeconds = 60;
    private Map<String, TierConfig> tiers;

    @Data
    public static class TierConfig {
        private int limit;
        private int windowSeconds;
    }
}
