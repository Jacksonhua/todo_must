package com.duotodo.common;

import java.util.Arrays;

/**
 * 订阅消息模板代号。
 *
 * <p>这个代号是**配置键**，也是 {@code user_push_quota.template_id} 里存的值。
 *
 * <p>只有一个模板：日常提醒和断卡通知共用。微信的一次性订阅是「用户 + 模板」维度，
 * 一次授权只能发一条，所以额度也只能有一个池 —— 拆成两个池会多记一次，
 * 第二条推送必然命中 43101（ADR-0003、ADR-0010）。
 *
 * @see AppProperties.Wechat#template(PushTemplate)
 */
public enum PushTemplate {

    /** 唯一的模板：邀请被接受、21:00 提醒、完成、推迟、断卡都用它。 */
    DAILY("daily");

    private final String key;

    PushTemplate(String key) {
        this.key = key;
    }

    public String getKey() {
        return key;
    }

    /**
     * 按配置键反查。未知键说明配置写错了，直接抛 —— 静默忽略会让推送悄悄消失。
     */
    public static PushTemplate of(String key) {
        return Arrays.stream(values())
                .filter(template -> template.key.equals(key))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("未知的订阅消息模板: " + key));
    }
}
