package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 一次推送尝试的结果。
 *
 * <p>只有 {@link #SUCCESS} / {@link #FAILED} 对应扣了 1 次额度；
 * {@code SKIPPED_*} 是「没发」—— 额度不足或接收方没 openid。
 */
public enum PushResult {

    SUCCESS(1, "成功"),

    FAILED(2, "失败"),

    SKIPPED_NO_QUOTA(3, "额度不足"),

    SKIPPED_NO_OPENID(4, "接收方没有 openid");

    @EnumValue
    private final int code;

    private final String label;

    PushResult(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
