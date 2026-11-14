package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

@ExtendWith(MockitoExtension.class)
class RateLimiterTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    private RateLimiter rateLimiter;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(Instant.parse("2026-11-14T00:00:00Z"), ZoneOffset.UTC);
        rateLimiter = new RateLimiter(redisTemplate, fixed);
    }

    @Test
    @DisplayName("脚本返回 1 → 放行")
    void allowsWhenUnderLimit() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any())).thenReturn(1L);

        assertThat(rateLimiter.tryAcquire("write:7:POST:/api/v1/goals/1/complete", 20, Duration.ofSeconds(60)))
                .isTrue();
    }

    @Test
    @DisplayName("脚本返回 0 → 拒绝")
    void deniesWhenOverLimit() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any())).thenReturn(0L);

        assertThat(rateLimiter.tryAcquire("write:7:POST:/api/v1/goals/1/complete", 20, Duration.ofSeconds(60)))
                .isFalse();
    }

    @Test
    @DisplayName("Redis 异常 → 直接抛出（宁可拦住，不要放过）")
    void redisFailurePropagates() {
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("redis down"));

        org.assertj.core.api.Assertions
                .assertThatThrownBy(() -> rateLimiter.tryAcquire("k", 1, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalStateException.class);
    }
}
