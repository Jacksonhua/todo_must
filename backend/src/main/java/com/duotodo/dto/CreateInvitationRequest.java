package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 生成邀请码：第一个目标的标题 + 可选的清单。
 *
 * <p>清单是**可选**的（0~5 项）—— 不填就是"只有一个标题"，跟以前完全一样。
 *
 * @param title 目标标题，≤20 字
 * @param items 子任务，可空
 */
public record CreateInvitationRequest(
        @NotBlank(message = "目标不能为空")
        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "目标最多 20 个字")
        String title,

        @Size(max = Constraints.MAX_GOAL_ITEMS, message = "最多 5 项子任务")
        List<@Valid GoalItemRequest> items) {
}
