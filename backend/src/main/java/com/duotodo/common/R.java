package com.duotodo.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Getter;

/**
 * 统一响应体。
 *
 * <p>约定：{@code code == 0} 表示成功；非 0 时 HTTP status = {@code code / 100}（整除），
 * 例如 {@code 40901 -> HTTP 409}。禁止一律返回 HTTP 200 再靠 code 表达错误。
 *
 * <p>{@code message} 面向开发者，不下发终端用户文案；用户文案由小程序端维护。
 *
 * @param <T> 业务数据类型
 */
@Getter
@JsonInclude(JsonInclude.Include.ALWAYS)
public class R<T> {

    private final int code;
    private final String message;
    private final T data;

    private R(int code, String message, T data) {
        this.code = code;
        this.message = message;
        this.data = data;
    }

    public static <T> R<T> ok(T data) {
        return new R<>(0, "ok", data);
    }

    public static <T> R<T> ok() {
        return new R<>(0, "ok", null);
    }

    public static <T> R<T> error(ErrorCode errorCode) {
        return new R<>(errorCode.getCode(), errorCode.getDefaultMessage(), null);
    }

    public static <T> R<T> error(ErrorCode errorCode, String message) {
        return new R<>(errorCode.getCode(), message, null);
    }
}
