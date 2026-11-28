package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * 改期请求。
 *
 * <p>新到期日由服务端算（今天 + 1），客户端只能改标题。
 *
 * @param title       目标内容；不传就沿用原标题
 * @param newDueDate  **已废弃**。老客户端还在传这个字段 —— 传了会被明确拒绝（42212），
 *                    而不是悄悄忽略：用户否则会以为自己选的日期生效了
 */
public record PostponeGoalRequest(
        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "目标最多 20 字")
        String title,

        LocalDate newDueDate) {
}
