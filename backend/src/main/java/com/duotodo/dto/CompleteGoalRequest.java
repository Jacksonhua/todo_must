package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.constraints.Size;

/**
 * 打卡请求。
 *
 * @param note         打卡心得，可空；只进站内，**不进微信模板**
 * @param nextTitle    下一条目标。**必填** —— 链不可断。
 * @param grantedDaily 这一次点击里拿到的「日常」订阅授权：明天 21:00 的提醒推给自己，
 *                     所以加在被监督者自己的额度上。不传或 false 只是不加额度
 */
public record CompleteGoalRequest(
        @Size(max = 255, message = "心得最多 255 字")
        String note,

        @Size(max = Constraints.MAX_GOAL_TITLE_LENGTH, message = "下一条目标最多 20 字")
        String nextTitle,

        Boolean grantedDaily) {
}
