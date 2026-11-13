package com.duotodo.service;

import com.duotodo.common.AppProperties;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

/**
 * session_key 的存放处。
 *
 * <p>session_key **只进 Redis**（带 TTL），**绝不落 MySQL** —— 它是微信侧的会话密钥，
 * 泄露了等于把用户的会话交出去。
 */
@Service
@RequiredArgsConstructor
public class SessionKeyStore {

    private static final String KEY_PREFIX = "wx:session:";

    private final RedisTemplate<String, String> redisTemplate;
    private final AppProperties appProperties;

    public void save(String openid, String sessionKey) {
        redisTemplate.opsForValue().set(KEY_PREFIX + openid, sessionKey, ttl());
    }

    public String find(String openid) {
        return redisTemplate.opsForValue().get(KEY_PREFIX + openid);
    }

    private Duration ttl() {
        return Duration.ofDays(appProperties.getWx().getSessionKeyTtlDays());
    }
}
