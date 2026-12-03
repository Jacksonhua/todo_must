package com.duotodo.config;

import com.duotodo.common.AppProperties;
import com.volcengine.tos.TOSV2;
import com.volcengine.tos.TOSV2ClientBuilder;
import com.volcengine.tos.transport.TransportConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 火山引擎 TOS 客户端。
 *
 * <p>只有 {@code app.tos.enabled=true} 时才建 Bean。没启用时上传会显式失败，
 * 不会静默退回本地盘 —— 否则生产环境以为在用对象存储，实际还在写单机磁盘。
 */
@Configuration
@RequiredArgsConstructor
public class TosConfig {

    private final AppProperties appProperties;

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "app.tos", name = "enabled", havingValue = "true")
    public TOSV2 tosClient() {
        AppProperties.Tos tos = appProperties.getTos();
        requireConfigured(tos);

        TransportConfig transport = new TransportConfig()
                .setConnectTimeoutMills(tos.getConnectTimeoutMillis())
                .setReadTimeoutMills(tos.getReadTimeoutMillis());
        return new TOSV2ClientBuilder().build(
                tos.getRegion(), tos.getEndpoint(), tos.getAccessKey(), tos.getSecretKey(), transport);
    }

    /**
     * 启用了就必须配全。缺项直接启动失败，比运行到用户上传时才报错好查。
     */
    private void requireConfigured(AppProperties.Tos tos) {
        requireText(tos.getEndpoint(), "app.tos.endpoint");
        requireText(tos.getRegion(), "app.tos.region");
        requireText(tos.getBucket(), "app.tos.bucket");
        requireText(tos.getAccessKey(), "app.tos.access-key");
        requireText(tos.getSecretKey(), "app.tos.secret-key");
        if (tos.getKeyPrefix() == null || tos.getKeyPrefix().isBlank()
                || !tos.getKeyPrefix().endsWith("/")) {
            throw new IllegalStateException("app.tos.key-prefix 必须以 / 结尾");
        }
    }

    private void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("已启用 TOS 但未配置 " + name + "，拒绝启动");
        }
    }
}
