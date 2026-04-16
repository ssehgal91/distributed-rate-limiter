package io.ratelimiter.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.ratelimiter.metrics.RateLimiterMetrics;
import io.ratelimiter.model.RateLimitResult;
import io.ratelimiter.service.SlidingWindowRateLimiterService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.util.Map;

@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class RateLimiterFilter extends OncePerRequestFilter {

    private final SlidingWindowRateLimiterService rateLimiterService;
    private final RateLimiterMetrics rateLimiterMetrics;
    private final ObjectMapper objectMapper;

    private static final String[] EXCLUDED_PATHS = {"/api/auth/", "/actuator/", "/api/status"};

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        for (String excluded : EXCLUDED_PATHS) {
            if (path.startsWith(excluded)) return true;
        }
        return false;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        String clientId = resolveClientId(request);
        String tier     = resolveTier(request);

        RateLimitResult result = rateLimiterService.isAllowed(clientId, tier);

        response.setHeader("X-RateLimit-Limit",     String.valueOf(getRateLimit(tier)));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(result.getRemainingRequests()));
        response.setHeader("X-RateLimit-Reset",     String.valueOf(result.getResetAfterMs()));
        response.setHeader("X-RateLimit-Tier",      tier);

        rateLimiterMetrics.recordRequest(clientId, tier, result.isAllowed());

        if (result.isAllowed()) {
            filterChain.doFilter(request, response);
        } else {
            log.warn("Rate limit exceeded: clientId={} tier={} count={}", clientId, tier, result.getCurrentCount());
            rateLimiterMetrics.recordThrottled(clientId, tier);
            sendRateLimitResponse(response, result);
        }
    }

    private String resolveClientId(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return "user:" + auth.getName();
        }
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isEmpty()) {
            return "ip:" + xForwardedFor.split(",")[0].trim();
        }
        return "ip:" + request.getRemoteAddr();
    }

    private String resolveTier(HttpServletRequest request) {
        Object tier = request.getAttribute("clientTier");
        return (tier != null) ? tier.toString() : "free";
    }

    private int getRateLimit(String tier) {
        return switch (tier) {
            case "premium"  -> 500;
            case "standard" -> 100;
            default         -> 20;
        };
    }

    private void sendRateLimitResponse(HttpServletResponse response, RateLimitResult result) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        Map<String, Object> body = Map.of(
                "status",       429,
                "error",        "Too Many Requests",
                "message",      "Rate limit exceeded. Please retry after " + (result.getResetAfterMs() / 1000) + " seconds.",
                "retryAfterMs", result.getResetAfterMs(),
                "tier",         result.getTier()
        );
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
