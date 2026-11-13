package com.duotodo.security;

/**
 * 认证主体。只放 userId —— **不放 openid、昵称、手机号**，
 * 避免令牌一旦泄漏就带出用户身份信息。
 *
 * @param userId 当前用户 id
 */
public record LoginUser(Long userId) {
}
