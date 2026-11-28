package com.duotodo.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 接受邀请的请求。
 *
 * <p>两个模板分开上报：一次点击可以同时申请 `daily` 和 `break`，但用户可能只勾了其中一个。
 * 分开才不会「开了日常就把断卡额度也加上」。
 *
 * <p>{@code false} 也能接受邀请，只是对应的额度不加。
 *
 * @param grantedDaily 是否拿到了日常模板的授权（给监督者自己）
 * @param grantedBreak 是否拿到了断卡模板的授权（给监督者自己）
 */
public record AcceptInvitationRequest(
        @NotNull(message = "缺少授权结果")
        Boolean grantedDaily,

        @NotNull(message = "缺少授权结果")
        Boolean grantedBreak) {
}
