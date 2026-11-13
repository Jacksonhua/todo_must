package com.duotodo.dto;

/**
 * 登录响应。
 *
 * @param token     JWT
 * @param userId    当前用户 id
 * @param nickname  昵称
 * @param avatarUrl 头像链接
 */
public record LoginResponse(String token, Long userId, String nickname, String avatarUrl) {
}
