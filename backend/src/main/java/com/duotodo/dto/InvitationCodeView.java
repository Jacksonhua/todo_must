package com.duotodo.dto;

import java.time.LocalDateTime;

/**
 * 邀请码视图（生成后返回给邀请人）。
 *
 * @param code      邀请码
 * @param expiresAt 过期时间
 * @param goalTitle 随邀请带上的第一个目标
 */
public record InvitationCodeView(String code, LocalDateTime expiresAt, String goalTitle) {
}
