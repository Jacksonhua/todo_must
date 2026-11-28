package com.duotodo.common;

import java.util.Arrays;

/**
 * 订阅消息模板代号。
 *
 * <p>这个代号是**配置键**，也是 {@code user_push_quota.template_id} 里存的值，
 * 两边必须用同一套字符串（{@code daily} / {@code break}）。
 *
 * <p>为什么是枚举而不是两个配置字段：{@code break} 是 Java 关键字，写不成属性名；
 * 用枚举 + Map 既能保住配置里的键名，也能在代码里避免散落的字符串字面量。
 *
 * @see AppProperties.Wechat#template(PushTemplate)
 */
public enum PushTemplate {

    /** 日常：邀请被接受、21:00 提醒、完成、推迟。 */
    DAILY("daily"),

    /**
     * 断卡：只在关系断掉时用，额度专属。
     *
     * <p>和 {@code daily} 分开是为了不被日常推送吃掉 —— 断卡是定时任务，没有点击动作，
     * 授权只能在建立关系时那一次点击里拿。
     */
    BREAK("break");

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
