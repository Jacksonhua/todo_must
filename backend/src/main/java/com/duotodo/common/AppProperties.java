package com.duotodo.common;

import java.util.LinkedHashMap;
import java.util.Map;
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
    private final Contract contract = new Contract();
    private final Wechat wechat = new Wechat();
    private final RateLimit rateLimit = new RateLimit();
    private final Upload upload = new Upload();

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

        /**
         * 邀请码覆盖几个自然日；1 表示只到今晚 24:00。
         *
         * <p>不能按「创建后 N×24 小时」算 —— 邀请里带的是**今天**的目标，
         * 第二天再接受会把昨天的目标当成今天到期。
         */
        private int expireDays = 1;
    }

    @Getter
    @Setter
    public static class Wechat {

        /** 调用微信接口的超时（毫秒）。超时是硬要求 —— 不能让微信拖垮我们的线程。 */
        private int timeoutMillis = 5000;

        /**
         * 订阅消息模板，键是模板代号（现在只有 {@code daily}）。
         *
         * <p>用 Map 而不是固定字段：以后真要申请第二个模板时，加一行配置就能接上，
         * 不用改属性名。键必须与 {@link PushTemplate#getKey()} 一致 —— 配置里写错一个字，
         * 取到的就是空模板，推送静默降级站内，很难查。
         */
        private Map<String, Subscribe> templates = new LinkedHashMap<>();

        /**
         * 取某个模板的配置。
         *
         * <p>没配就返回一份空配置（{@code templateId} 为空），调用方据此降级站内 ——
         * 不抛异常，因为「还没申请模板」是正常的开发期状态。
         */
        public Subscribe template(PushTemplate template) {
            Subscribe found = templates.get(template.getKey());
            // 每次给新实例而不是共享的默认值：调用方拿的是配置对象，改了也不该污染别人
            return found == null ? new Subscribe() : found;
        }
    }

    @Getter
    @Setter
    public static class Subscribe {

        /** 订阅消息模板 id（微信后台申请）。 */
        private String templateId = "";

        /**
         * 模板字段名。**必须**与微信后台「服务状态提醒」模板一致，
         * 否则微信返回 47003 参数错误。
         *
         * <p>四个字段的类型也不同：{@code phrase3} 只能放 5 个以内汉字，
         * 所以状态文案只能用短词（已完成 / 未完成 / 已改期 / 已接受 / 已断卡）。
         */
        private String fieldNickname = "thing2";

        private String fieldGoal = "thing1";

        private String fieldTime = "thing4";

        private String fieldStatus = "phrase3";

        /** 落地页路径；{@code {eventId}} 会被替换成实际的事件 id。 */
        private String page = "pages/event/event?eventId={eventId}";

        /** 时间字段格式。 */
        private String timeFormat = "yyyy年M月d日 HH:mm";

        /**
         * 模板里 {@code thing} 字段的长度上限（20 字，超了返回 47003）。
         *
         * <p>{@code phrase3} 的上限更小（5 个汉字），但它只放固定的状态文案，
         * 由 {@link com.duotodo.entity.EventType#getLabel()} 保证不超。
         */
        private int maxFieldLength = 20;
    }

    @Getter
    @Setter
    public static class Contract {

        /**
         * 一张豁免的有效期（天）。
         *
         * <p>7 天是为了「刚好覆盖下一次里程碑」：每连续 7 天履约再给一张，
         * 有效期比 7 天短就会在拿到下一张之前先过期。
         */
        private int immunityDays = 7;
    }

    @Getter
    @Setter
    public static class RateLimit {

        /** 写接口：每个用户每个接口在窗口内最多 N 次。 */
        private int writeLimit = 20;

        /** 写接口的限流窗口（秒）。 */
        private int writeWindowSeconds = 60;

        /**
         * 接受邀请码：同一 IP + 邀请码 在窗口内最多 N 次 —— 防连续枚举邀请码。
         */
        private int invitationLimit = 5;

        /** 邀请码枚举防护的窗口（秒）。 */
        private int invitationWindowSeconds = 60;
    }

    @Getter
    @Setter
    public static class Upload {

        /** 头像存哪（本地目录）。多实例部署要换成对象存储。 */
        private String directory = "uploads";

        /** 头像的 URL 前缀。客户端只允许提交这个前缀开头的路径。 */
        private String urlPrefix = "/uploads/";

        /**
         * 对外访问地址（含 scheme + host，如 {@code https://wx.example.com}）。
         *
         * <p>反向代理后面必须配：Tomcat 看到的是 Nginx 转来的 HTTP，直接按请求拼
         * 会生成 {@code http://...}，小程序会当作混合内容拦掉。
         * 留空时退回请求上下文 —— 本机直连开发不需要配。
         */
        private String publicBaseUrl = "";

        /** 单张头像的大小上限（字节）。 */
        private long maxAvatarBytes = 2L * 1024 * 1024;
    }
}
