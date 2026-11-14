package com.duotodo.service;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

/**
 * 限流器 —— Redis 滑动窗口。
 *
 * <p>用 Lua 脚本保证「清理旧记录 → 计数 → 记本次」是**原子的**：
 * 拆成三条命令的话，并发请求会各自读到清理前的计数，一起放行，限流就漏了。
 */
@Service
@RequiredArgsConstructor
public class RateLimiter {

    private static final String SCRIPT = """
            local key = KEYS[1]
            local now = tonumber(ARGV[1])
            local window = tonumber(ARGV[2])
            local limit = tonumber(ARGV[3])
            redis.call('ZREMRANGEBYSCORE', key, 0, now - window)
            local count = redis.call('ZCARD', key)
            if count >= limit then
              redis.call('PEXPIRE', key, window)
              return 0
            end
            redis.call('ZADD', key, now, ARGV[4])
            redis.call('PEXPIRE', key, window)
            return 1
            """;

    private static final DefaultRedisScript<Long> SLIDING_WINDOW = new DefaultRedisScript<>(SCRIPT, Long.class);

    private final RedisTemplate<String, String> redisTemplate;
    private final Clock clock;

    /**
     * 试着占用一次配额。
     *
     * @return true = 在限额内，允许；false = 超限
     */
    public boolean tryAcquire(String key, int limit, Duration window) {
        Long allowed = redisTemplate.execute(
                SLIDING_WINDOW,
                List.of("ratelimit:" + key),
                String.valueOf(clock.millis()),
                String.valueOf(window.toMillis()),
                String.valueOf(limit),
                UUID.randomUUID().toString());
        return allowed != null && allowed == 1L;
    }
}
