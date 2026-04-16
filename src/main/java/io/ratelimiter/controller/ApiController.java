package io.ratelimiter.controller;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ApiController {

    @GetMapping("/status")
    public ResponseEntity<Map<String, String>> status() {
        return ResponseEntity.ok(Map.of("status", "UP", "service", "distributed-rate-limiter"));
    }

    @GetMapping("/data")
    public ResponseEntity<Map<String, Object>> getData(Authentication auth, HttpServletResponse response) {
        return ResponseEntity.ok(Map.of(
                "message",            "Request allowed",
                "user",               auth.getName(),
                "tier",               auth.getAuthorities().iterator().next().getAuthority(),
                "rateLimitRemaining", response.getHeader("X-RateLimit-Remaining")
        ));
    }

    @PostMapping("/process")
    public ResponseEntity<Map<String, String>> process(
            @RequestBody(required = false) Map<String, Object> body,
            Authentication auth) {
        return ResponseEntity.ok(Map.of("message", "Processed successfully", "user", auth.getName()));
    }
}
