package com.duotodo.dto;

import java.time.LocalDateTime;

/**
 * 邀请码详情（分享卡片落地页用）。
 *
 * <p>**不含**邀请人的 userId —— 对方还没加入关系，不该拿到内部 id。
 *
 * @param nickname  邀请人的昵称
 * @param avatarUrl 邀请人的头像
 * @param goalTitle 邀请人的第一个目标
 * @param expiresAt 过期时间
 * @param joined    当前用户是否已经接受过、且关系仍在进行中 —— 是就直接回首页
 */
public record InvitationView(String nickname, String avatarUrl, String goalTitle, LocalDateTime expiresAt,
                             boolean joined) {
}
