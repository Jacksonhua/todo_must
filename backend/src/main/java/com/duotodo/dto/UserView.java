package com.duotodo.dto;

/**
 * 用户视图。**不包含 openid** —— openid 是微信侧的身份标识，不该外泄给客户端。
 *
 * @param userId    用户 id
 * @param nickname  昵称
 * @param avatarUrl 头像链接
 */
public record UserView(Long userId, String nickname, String avatarUrl) {
}
