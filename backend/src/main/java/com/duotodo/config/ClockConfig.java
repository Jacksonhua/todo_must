package com.duotodo.config;

import com.duotodo.common.AppProperties;
import java.time.Clock;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 全局时钟。
 *
 * <p>业务代码**不直接调** {@code LocalDateTime.now()}，一律通过注入的 {@link Clock}。
 * 这样"到期日 21:00 判定""补打窗口"这类与时间强相关的逻辑才能被测试固定住。
 */
@Configuration
@RequiredArgsConstructor
public class ClockConfig {

    private final AppProperties appProperties;

    @Bean
    public Clock clock() {
        return Clock.system(ZoneId.of(appProperties.getTime().getZone()));
    }
}
