--[[
  Sliding Window Rate Limiter — Lua script executed atomically in Redis.

  How it works:
  - Uses a Redis Sorted Set (ZSET) where each member is a unique request ID
    and the score is the request timestamp in milliseconds.
  - On each request:
      1. Remove all entries older than (now - windowMs)  → slide the window
      2. Count remaining entries                         → current count in window
      3. If count < limit  → add the new request, return allowed=1
      4. If count >= limit → reject,              return allowed=0

  Atomicity guarantee: the entire script runs as a single Redis command.
  No other client can interleave between the ZREMRANGEBYSCORE and ZADD,
  which eliminates race conditions across multiple app instances.

  KEYS[1]  : rate limit key  e.g. "rl:user:alice:60"
  ARGV[1]  : current timestamp in milliseconds
  ARGV[2]  : window size in milliseconds
  ARGV[3]  : max allowed requests in the window
  ARGV[4]  : unique request ID (UUID — ensures members are distinct)

  Returns: { allowed, currentCount, remaining, resetAfterMs }
]]

local key         = KEYS[1]
local now         = tonumber(ARGV[1])
local windowMs    = tonumber(ARGV[2])
local limit       = tonumber(ARGV[3])
local requestId   = ARGV[4]
local windowStart = now - windowMs

-- 1. Remove requests that have slid outside the window
redis.call('ZREMRANGEBYSCORE', key, '-inf', windowStart)

-- 2. Count requests currently inside the window
local currentCount = redis.call('ZCARD', key)

-- 3. Enforce limit
if currentCount < limit then
    -- Allow: record this request with its timestamp as the score
    redis.call('ZADD', key, now, requestId)
    -- Auto-expire the key after one window to avoid unbounded memory growth
    redis.call('PEXPIRE', key, windowMs)
    local remaining = limit - currentCount - 1
    return { 1, currentCount + 1, remaining, windowMs }
else
    -- Reject: tell the client when the oldest request exits the window
    local oldest = redis.call('ZRANGE', key, 0, 0, 'WITHSCORES')
    local resetAfterMs = windowMs
    if #oldest > 0 then
        resetAfterMs = windowMs - (now - tonumber(oldest[2]))
    end
    return { 0, currentCount, 0, resetAfterMs }
end
