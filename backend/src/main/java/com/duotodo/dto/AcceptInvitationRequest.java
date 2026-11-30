package com.duotodo.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 接受邀请的请求。
 *
 * <p>只有一个订阅模板，所以只有一个授权结果。{@code false} 也能接受邀请，只是不加额度（降级站内）。
 *
 * @param grantedDaily 是否拿到了订阅授权（给监督者自己）
 */
public record AcceptInvitationRequest(
        @NotNull(message = "缺少授权结果")
        Boolean grantedDaily) {
}
