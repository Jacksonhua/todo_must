package com.duotodo.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 评论 + 确认的请求。
 *
 * @param content      评论内容，可空（只确认不评论）
 * @param grantedDaily 是否拿到了日常模板的授权 —— 只有拿到才给确认者加额度
 */
public record InteractionRequest(
        @Size(max = 255, message = "评论最多 255 字")
        String content,

        @NotNull(message = "缺少授权结果")
        Boolean grantedDaily) {
}
