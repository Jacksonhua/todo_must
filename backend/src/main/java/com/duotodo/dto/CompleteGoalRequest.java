package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.constraints.Size;

/**
 * 打卡的请求。
 *
 * @param note      打卡心得，可空；只进小程序，**不进微信模板**
 * @param nextTitle 下一个目标。**必填** —— 链不可断。
 */
public record CompleteGoalRequest(
        @Size(max = 255, message = "心得最多 255 个字")
        String note,

        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "下一个目标最多 20 个字")
        String nextTitle) {
}
