package com.duotodo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Redis 配置。
 */
@Configuration
public class RedisConfig {

    /**
     * key 与 value 都用字符串序列化。
     *
     * <p>{@code session_key} 本身就是字符串，读缓存统一存 JSON 字符串。
     * 刻意**不**开启 Jackson 的多态类型解析 —— 那会把一段 JSON 当成对象图来还原，
     * 平白多出一个反序列化攻击面。
     */
    @Bean
    public RedisTemplate<String, String> redisTemplate(RedisConnectionFactory connectionFactory) {
        RedisTemplate<String, String> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        StringRedisSerializer serializer = new StringRedisSerializer();
        template.setKeySerializer(serializer);
        template.setValueSerializer(serializer);
        template.setHashKeySerializer(serializer);
        template.setHashValueSerializer(serializer);
        return template;
    }
}
