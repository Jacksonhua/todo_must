package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 只有一个目标标题的请求体。生成邀请码、创建目标共用。
 *
 * @param title 目标内容
 */
public record GoalTitleRequest(
        @NotBlank(message = "目标不能为空")
        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "目标最多 20 个字")
        String title) {
}
