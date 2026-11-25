package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 一条子任务的输入。
 *
 * <p>{@code id} 为空表示新增。带 id 的是"改这一项"：服务端**只改文字和标记，
 * 不动 {@code done}** —— 勾选进度和改措辞是两件事，混在一次提交里很容易被覆盖。
 *
 * @param id          已存在时为该项 id，新增时为 null
 * @param title       内容，≤20 字
 * @param important   重要
 * @param urgent      紧急
 * @param repeatDaily 每天重复
 */
public record GoalItemRequest(
        Long id,

        @NotBlank(message = "子任务不能为空")
        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "子任务最多 20 个字")
        String title,

        boolean important,
        boolean urgent,
        boolean repeatDaily) {
}
