package com.duotodo.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 接受邀请的请求。
 *
 * @param granted 前端是否拿到了微信订阅授权。{@code false} 也能接受，只是没有初始额度。
 */
public record AcceptInvitationRequest(
        @NotNull(message = "缺少授权结果")
        Boolean granted) {
}
