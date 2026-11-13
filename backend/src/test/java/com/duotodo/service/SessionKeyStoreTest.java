package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class SessionKeyStoreTest {

    private static final String OPENID = "o-123456";

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private SessionKeyStore store;

    @BeforeEach
    void setUp() {
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        AppProperties appProperties = new AppProperties();
        appProperties.getWx().setSessionKeyTtlDays(7);
        store = new SessionKeyStore(redisTemplate, appProperties);
    }

    @Test
    @DisplayName("保存时用带前缀的 key，并带上配置的 TTL")
    void saveUsesPrefixedKeyAndTtl() {
        store.save(OPENID, "session-key-value");

        verify(valueOperations).set(eq("wx:session:" + OPENID), eq("session-key-value"), any(Duration.class));
    }

    @Test
    @DisplayName("读取时用同样的 key")
    void findUsesSameKey() {
        when(valueOperations.get("wx:session:" + OPENID)).thenReturn("session-key-value");

        assertThat(store.find(OPENID)).isEqualTo("session-key-value");
    }

    @Test
    @DisplayName("读不到时返回 null")
    void findMissing() {
        when(valueOperations.get("wx:session:" + OPENID)).thenReturn(null);

        assertThat(store.find(OPENID)).isNull();
    }
}
