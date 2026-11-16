package com.duotodo.dto;

import jakarta.validation.constraints.Size;

/**
 * 更新当前用户的资料。
 *
 * @param nickname 昵称，可空（空则不改）
 * @param avatarUrl 头像路径，可空；非空时必须是服务端自己发出去的路径
 */
public record UserProfileRequest(
        @Size(max = 32, message = "昵称最多 32 个字")
        String nickname,

        @Size(max = 255, message = "头像路径过长")
        String avatarUrl) {
}
