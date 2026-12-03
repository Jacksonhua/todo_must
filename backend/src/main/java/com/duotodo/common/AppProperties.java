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
    private final Tos tos = new Tos();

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

        /**
         * 历史头像的本地目录，只读兜底。
         *
         * <p>新头像一律写 TOS；这个目录只为迁移期已经存在的
         * {@code /uploads/xxx.png} 留一条读路径，避免老用户头像当场失效。
         */
        private String directory = "uploads";

        /** 头像的 URL 前缀。客户端只允许提交这个前缀开头的路径。 */
        private String urlPrefix = "/uploads/";

        /** 单张头像的大小上限（字节）。 */
        private long maxAvatarBytes = 2L * 1024 * 1024;
    }

    /**
     * 火山引擎 TOS 对象存储。
     *
     * <p>AK/SK 是秘密，只能由环境变量或本机 {@code application-local.yml} 注入。
     * 没启用时上传会明确失败（50303），**不会**静默退回本地盘。
     */
    @Getter
    @Setter
    public static class Tos {

        /** 是否启用 TOS。生产环境必须为 true，否则头像上传不可用。 */
        private boolean enabled = false;

        /** 服务端点，如 {@code tos-cn-beijing.volces.com}。 */
        private String endpoint = "";

        /** 地域，如 {@code cn-beijing}。 */
        private String region = "";

        /** 桶名。 */
        private String bucket = "";

        /** Access Key。 */
        private String accessKey = "";

        /** Secret Key。 */
        private String secretKey = "";

        /**
         * 对象 key 前缀。
         *
         * <p>必须和 {@link Upload#getUrlPrefix()} 对应：URL 是
         * {@code /uploads/xxx.png}，对象 key 就是 {@code uploads/xxx.png}。
         */
        private String keyPrefix = "uploads/";

        /** 连接超时（毫秒）。外部依赖必须有超时，不能让 TOS 拖住请求线程。 */
        private int connectTimeoutMillis = 3000;

        /** 读取超时（毫秒）。 */
        private int readTimeoutMillis = 10000;
    }
}
