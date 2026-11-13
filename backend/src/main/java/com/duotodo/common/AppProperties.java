package com.duotodo.common;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 应用级可调参数。
 *
 * <p>只放**会变的东西**：时区、密钥、有效期、阈值。
 * 业务状态值（关系状态、目标状态、事件类型）不在这里 —— 那些是枚举，
 * 见 {@code docs/tech-stack.md} §5。
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Time time = new Time();

    @Getter
    @Setter
    public static class Time {

        /**
         * 全局时区。到期日判定、21:00 检查、小程序端显示日期都按它算，
         * **不跟设备时区走** —— 否则跨时区时提醒会打到错误的日期上。
         */
        private String zone = "Asia/Shanghai";
    }
}
