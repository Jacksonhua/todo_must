package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 创建邀请码的请求。
 *
 * @param title 被监督者的第一个目标
 */
public record CreateInvitationRequest(
        @NotBlank(message = "目标不能为空")
        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "目标最多 20 个字")
        String title) {
}
