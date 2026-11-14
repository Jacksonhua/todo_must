package com.duotodo.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 评论 + 确认的请求。
 *
 * @param content 评论内容，可空（只确认不评论）
 * @param granted 前端是否拿到了微信订阅授权
 */
public record InteractionRequest(
        @Size(max = 255, message = "评论最多 255 个字")
        String content,

        @NotNull(message = "缺少授权结果")
        Boolean granted) {
}
