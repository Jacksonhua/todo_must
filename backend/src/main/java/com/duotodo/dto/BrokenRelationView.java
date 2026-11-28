package com.duotodo.dto;

/**
 * 一段已经断掉的关系（按代次，只读）。
 *
 * <p>断卡后关系从首页消失是最糟的：用户看到的是「我的关系不见了」，而不是「我断卡了」。
 * 这张卡片要能说明白：哪一代断了、断之前连胜几天、可以重新邀请。
 *
 * @param supervisedId        被监督者
 * @param supervisorId        监督者
 * @param counterpartNickname 对方昵称（相对当前用户）
 * @param counterpartAvatarUrl 对方头像（绝对地址）
 * @param iAmSupervised       当前用户是这一段的被监督者吗 —— 决定文案
 * @param generation          第几代
 * @param streakCount         断卡时的连胜天数
 * @param immunityExpiresAt   断卡时的豁免状态（通常为空，留着用于解释「为什么没被豁免救下」）
 */
public record BrokenRelationView(Long supervisedId, Long supervisorId, String counterpartNickname,
                                 String counterpartAvatarUrl, boolean iAmSupervised,
                                 int generation, int streakCount,
                                 java.time.LocalDateTime immunityExpiresAt) {
}
