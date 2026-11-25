package com.duotodo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 写一条留言。
 *
 * @param content 内容，≤255 字（和打卡心得同一个上限）
 */
public record CreateGoalNoteRequest(
        @NotBlank(message = "留言不能为空")
        @Size(max = 255, message = "留言最多 255 个字")
        String content) {
}
