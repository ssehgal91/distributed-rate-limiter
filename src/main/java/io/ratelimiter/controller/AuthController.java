package io.ratelimiter.controller;

import io.ratelimiter.service.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final JwtService jwtService;

    @PostMapping("/token")
    public ResponseEntity<Map<String, String>> generateToken(@RequestBody Map<String, String> request) {
        String username = request.getOrDefault("username", "anonymous");
        String tier     = request.getOrDefault("tier", "free");

        if (!tier.matches("free|standard|premium")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Invalid tier. Must be: free, standard, or premium"));
        }

        String token = jwtService.generateToken(username, tier);
        return ResponseEntity.ok(Map.of(
                "token",    token,
                "username", username,
                "tier",     tier,
                "message",  "Use this token in: Authorization: Bearer <token>"
        ));
    }
}
