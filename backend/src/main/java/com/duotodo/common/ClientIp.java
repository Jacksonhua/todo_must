package com.duotodo.common;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 客户端 IP。
 */
public final class ClientIp {

    private ClientIp() {
    }

    /**
     * 取真实客户端 IP。
     *
     * <p>优先取 {@code X-Forwarded-For} 的第一段 —— 小程序直连时用它拿不到，
     * 但**前提是反向代理必须覆写这个头**（客户端可以伪造它）。
     * 拿不到就用 TCP 对端地址（代理的 IP）。
     */
    public static String of(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
