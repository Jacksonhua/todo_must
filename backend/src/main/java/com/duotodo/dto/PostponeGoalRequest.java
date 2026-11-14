package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 改期的请求。
 *
 * @param newDueDate 新的到期日；不能早于今天
 * @param title      新目标内容；不填就沿用旧标题
 */
public record PostponeGoalRequest(
        @NotNull(message = "新的到期日不能为空")
        LocalDate newDueDate,

        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "目标最多 20 个字")
        String title) {
}
