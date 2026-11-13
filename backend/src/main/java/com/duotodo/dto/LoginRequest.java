package com.duotodo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 登录请求。
 *
 * @param code     wx.login 拿到的临时凭证（5 分钟有效、一次性）
 * @param nickname 昵称，可选（首次登录时填，用于头像昵称填写能力）
 */
public record LoginRequest(
        @NotBlank(message = "code 不能为空")
        @Size(max = 256, message = "code 过长")
        String code,

        @Size(max = 32, message = "昵称最多 32 个字")
        String nickname) {
}
