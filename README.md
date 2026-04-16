# Distributed Rate Limiter

A production-grade distributed rate limiter built with **Java 17**, **Spring Boot 3**, **Redis Cluster**, and **Prometheus/Grafana** — implementing the **Sliding Window** algorithm via atomic Lua scripts.

![CI/CD](https://github.com/ssehgal91/distributed-rate-limiter/actions/workflows/ci-cd.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.2-green)
![Redis](https://img.shields.io/badge/Redis-7.2%20Cluster-red)
![License](https://img.shields.io/badge/license-MIT-blue)

---

## Why I Built This

Rate limiting is one of the most common system design problems asked in senior engineering interviews — and one of the hardest to implement correctly in a distributed environment. Most tutorials show a single-node solution that breaks down under horizontal scaling.

This project solves the real problems:
- **Race conditions** across multiple app instances (solved via atomic Lua)
- **Clock skew** in distributed systems (solved via server-side timestamps in Redis)
- **Redis node failure** (solved via fail-open strategy + cluster replication)
- **Tier-based limits** per client (solved via JWT claims + configurable tiers)

---

## Architecture

```
┌─────────────┐     JWT Token      ┌──────────────────────────────────────────────┐
│   Client    │ ─────────────────► │            Spring Boot App                   │
└─────────────┘                    │                                              │
                                   │  ┌─────────────────┐  ┌──────────────────┐  │
                                   │  │  JwtAuthFilter  │  │ RateLimiterFilter│  │
                                   │  │  (validates JWT,│  │ (checks Redis,   │  │
                                   │  │   extracts tier)│  │  sets headers)   │  │
                                   │  └────────┬────────┘  └────────┬─────────┘  │
                                   │           │                     │            │
                                   │           ▼                     ▼            │
                                   │  ┌──────────────────────────────────────┐   │
                                   │  │     SlidingWindowRateLimiterService  │   │
                                   │  │   executes Lua script atomically     │   │
                                   │  └──────────────────┬───────────────────┘   │
                                   └─────────────────────┼──────────────────────-┘
                                                         │
                                   ┌─────────────────────▼──────────────────────┐
                                   │           Redis Cluster (3 nodes)           │
                                   │                                             │
                                   │  ┌──────────┐ ┌──────────┐ ┌──────────┐   │
                                   │  │  Node 1  │ │  Node 2  │ │  Node 3  │   │
                                   │  │ :7001    │ │ :7002    │ │ :7003    │   │
                                   │  └──────────┘ └──────────┘ └──────────┘   │
                                   │   ZSET key: rl:{clientId}:{windowSeconds}  │
                                   └────────────────────────────────────────────┘

                                   ┌─────────────────────────────────────────────┐
                                   │  Observability Stack                        │
                                   │  Prometheus (scrapes /actuator/prometheus)  │
                                   │  Grafana (dashboards on port 3000)          │
                                   └─────────────────────────────────────────────┘
```

---

## How the Sliding Window Algorithm Works

The core algorithm runs as a **single atomic Lua script** in Redis, eliminating race conditions entirely.

```
Time window: 60 seconds
Limit: 5 requests

Timeline ──────────────────────────────────────────────────────────►
         t=0   t=10  t=20  t=30  t=40  t=50  t=60  t=70

Request:  R1    R2    R3    R4    R5    R6          R7

At t=50:  Window = [t=-10 → t=50]
          Requests in window: R1,R2,R3,R4,R5 = 5 → R6 REJECTED ✗

At t=70:  Window = [t=10 → t=70]
          R1 slides OUT of window → count = 4 → R7 ALLOWED ✓
```

Unlike **Fixed Window** (which allows 2x bursts at window boundaries) or **Token Bucket** (complex state), the sliding window gives precise, fair limiting with O(log N) Redis operations.

---

## Tech Stack

| Layer | Technology | Why |
|---|---|---|
| Language | Java 17 | Records, sealed classes, modern APIs |
| Framework | Spring Boot 3.2 | Industry standard, production-ready |
| Rate Limit Store | Redis 7.2 Cluster | Sub-millisecond latency, atomic Lua, built-in expiry |
| Algorithm | Sliding Window via Lua | Atomic, no race conditions, precise |
| Auth | Spring Security + JWT | Stateless, scalable, tier claims |
| Metrics | Micrometer + Prometheus | Industry standard observability |
| Dashboards | Grafana | Real-time throttle visualisation |
| Containers | Docker + Docker Compose | One-command local setup |
| CI/CD | GitHub Actions | Build → Test → Security scan → Docker push |

---

## Project Structure

```
distributed-rate-limiter/
├── src/main/java/com/sakshi/ratelimiter/
│   ├── config/
│   │   ├── RedisConfig.java            # Redis cluster + Lua script bean
│   │   ├── SecurityConfig.java         # JWT filter chain
│   │   └── RateLimiterProperties.java  # Tier config binding
│   ├── filter/
│   │   ├── JwtAuthenticationFilter.java  # Validates JWT, extracts tier
│   │   └── RateLimiterFilter.java        # Core intercept + header injection
│   ├── service/
│   │   ├── SlidingWindowRateLimiterService.java  # Executes Lua script
│   │   └── JwtService.java                       # Token generation/validation
│   ├── metrics/
│   │   └── RateLimiterMetrics.java   # Prometheus counters
│   ├── controller/
│   │   ├── AuthController.java       # Token issuance endpoint
│   │   └── ApiController.java        # Sample protected endpoints
│   └── model/
│       └── RateLimitResult.java
├── src/main/resources/
│   ├── scripts/sliding_window.lua    # ← The core algorithm
│   ├── application.yml
│   └── application-local.yml
├── src/test/
│   └── SlidingWindowRateLimiterServiceTest.java
├── redis/
│   ├── redis-node-1.conf
│   ├── redis-node-2.conf
│   └── redis-node-3.conf
├── prometheus/
│   ├── prometheus.yml
│   └── grafana-datasource.yml
├── .github/workflows/ci-cd.yml
├── Dockerfile
└── docker-compose.yml
```

---

## Getting Started

### Prerequisites
- Docker & Docker Compose
- Java 17+ (for local development)
- Maven 3.9+

### Run with Docker Compose (Recommended)

```bash
# Clone the repo
git clone https://github.com/ssehgal91/distributed-rate-limiter.git
cd distributed-rate-limiter

# Start everything: app + Redis cluster + Prometheus + Grafana
docker-compose up --build

# Initialise the Redis cluster (first time only)
docker exec -it redis-node-1 redis-cli --cluster create \
  redis-node-1:7001 redis-node-2:7002 redis-node-3:7003 \
  --cluster-replicas 0 --cluster-yes
```

Services available at:
| Service | URL |
|---|---|
| Rate Limiter API | http://localhost:8080 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 (admin/admin) |

### Run Locally (Single Redis)

```bash
# Start a single Redis instance
docker run -d -p 6379:6379 redis:7.2-alpine

# Run the app with local profile
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

---

## API Reference

### 1. Get a JWT Token

```bash
curl -X POST http://localhost:8080/api/auth/token \
  -H "Content-Type: application/json" \
  -d '{"username": "alice", "tier": "premium"}'
```

Response:
```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9...",
  "username": "alice",
  "tier": "premium"
}
```

### 2. Make an Authenticated Request

```bash
curl http://localhost:8080/api/data \
  -H "Authorization: Bearer eyJhbGciOiJIUzI1NiJ9..."
```

Response headers on every request:
```
X-RateLimit-Limit:     500
X-RateLimit-Remaining: 499
X-RateLimit-Reset:     60000
X-RateLimit-Tier:      premium
```

### 3. Rate Limit Exceeded (HTTP 429)

```json
{
  "status": 429,
  "error": "Too Many Requests",
  "message": "Rate limit exceeded. Please retry after 42 seconds.",
  "retryAfterMs": 42000,
  "tier": "free"
}
```

---

## Rate Limit Tiers

| Tier | Requests | Window |
|---|---|---|
| `free` | 20 | 60 seconds |
| `standard` | 100 | 60 seconds |
| `premium` | 500 | 60 seconds |

Tiers are embedded in the JWT as a claim and resolved per-request — no database lookup needed.

---

## Observability

### Prometheus Metrics

| Metric | Description |
|---|---|
| `rate_limiter_requests_total{tier, allowed}` | All rate limit evaluations |
| `rate_limiter_throttled_total{tier}` | Throttled (429) responses |

### Useful Grafana Queries

```promql
# Requests per second by tier
rate(rate_limiter_requests_total[1m])

# Throttle rate (% of requests rejected)
rate(rate_limiter_throttled_total[5m])
  / rate(rate_limiter_requests_total[5m]) * 100

# Alert: throttle rate > 10% for 5 minutes
rate(rate_limiter_throttled_total[5m]) > 0.1
```

---

## Design Decisions

**Why Lua script instead of MULTI/EXEC transactions?**
Redis Lua scripts execute atomically — no other command runs between ZREMRANGEBYSCORE and ZADD. With MULTI/EXEC, other clients can interleave between the watch and exec, causing race conditions under high concurrency.

**Why fail-open on Redis errors?**
Failing closed (blocking all requests when Redis is down) causes a full service outage — worse than allowing some extra requests through. This is the same strategy used by Stripe and GitHub APIs.

**Why Sorted Set (ZSET) instead of a counter?**
A simple counter can't implement sliding window — it only supports fixed window. ZSET stores individual request timestamps, allowing precise sliding removal. The trade-off is slightly higher memory use, which is negligible at scale.

---

## Running Tests

```bash
mvn test
```

Tests use Mockito to mock Redis — no running Redis required for unit tests.

---

## Author

**Sakshi Sehgal** — [github.com/ssehgal91](https://github.com/ssehgal91) · [LinkedIn](https://linkedin.com/in/)
