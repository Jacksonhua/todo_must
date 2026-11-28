package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 创建邀请码：第一个目标的标题 + 可选的清单。
 *
 * <p>清单是**可选**的（0~5 条）—— 允许用户"只想清楚一件事"。
 *
 * <p>{@code grantedDaily} / {@code grantedBreak} 是生成邀请码那一次点击里拿到的订阅授权结果。
 * 被监督者才是之后要收「21:00 提醒」和「邀请被接受」的人，所以额度记在他自己名下。
 * 不传或 {@code false} 只是不加额度，邀请码照常生成。
 *
 * @param title        目标标题，≤20 字
 * @param items        子任务，可空
 * @param grantedDaily 是否拿到了日常模板的授权
 * @param grantedBreak 是否拿到了断卡模板的授权
 */
public record CreateInvitationRequest(
        @NotBlank(message = "目标不能为空")
        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "目标最多 20 字")
        String title,

        @Size(max = Constraints.MAX_GOAL_ITEMS, message = "最多 5 个子任务")
        List<@Valid GoalItemRequest> items,

        Boolean grantedDaily,

        Boolean grantedBreak) {
}
