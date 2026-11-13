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
    private final Jwt jwt = new Jwt();
    private final Wx wx = new Wx();
    private final Invite invite = new Invite();

    @Getter
    @Setter
    public static class Time {

        /**
         * 全局时区。到期日判定、21:00 检查、小程序端显示日期都按它算，
         * **不跟设备时区走** —— 否则跨时区时提醒会打到错误的日期上。
         */
        private String zone = "Asia/Shanghai";
    }

    @Getter
    @Setter
    public static class Jwt {

        /**
         * JWT 签名密钥。**必须**由环境变量注入：不入库、不进代码、不进提交版本。
         * HS256 要求密钥至少 256 位，不足会在启动时直接失败。
         */
        private String secret = "";

        /** 令牌有效期（天）。不做 refresh token，过期就重新走 wx.login。 */
        private int expireDays = 7;

        /** 签发者标识，写进 payload 便于排查。 */
        private String issuer = "duotodo";
    }

    @Getter
    @Setter
    public static class Wx {

        /** 小程序 AppId。 */
        private String appid = "";

        /** 小程序 AppSecret。**必须**由环境变量注入。 */
        private String secret = "";

        /**
         * session_key 在 Redis 里的存活时长（天）。
         * session_key 只放 Redis，**不落 MySQL**。
         */
        private int sessionKeyTtlDays = 7;
    }

    @Getter
    @Setter
    public static class Invite {

        /** 邀请码有效期（天）。 */
        private int expireDays = 7;
    }
}
