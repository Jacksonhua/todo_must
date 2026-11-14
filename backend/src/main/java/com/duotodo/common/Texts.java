package com.duotodo.common;

import java.util.Objects;

/**
 * 文本处理。
 */
public final class Texts {

    private Texts() {
    }

    /**
     * 按**码点**截断到指定长度。
     *
     * <p>微信订阅消息的 {@code thing} 字段上限是 20 字，超了直接报 {@code 47003} 参数错误 ——
     * 不截断，推送就废。昵称、目标标题都要过这里。
     *
     * <p>按码点而不是 char 截断，是为了不把 emoji 劈成半个（半个 emoji 是乱码，
     * 而且可能被算成两个字符）。
     */
    public static String truncate(String value, int maxLength) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int codePoints = value.codePointCount(0, value.length());
        if (codePoints <= maxLength) {
            return value;
        }
        int endIndex = value.offsetByCodePoints(0, maxLength);
        return value.substring(0, endIndex);
    }

    /**
     * 模板里的固定文案。
     */
    public static String orDefault(String value, String fallback) {
        return Objects.requireNonNullElse(value, fallback);
    }
}
