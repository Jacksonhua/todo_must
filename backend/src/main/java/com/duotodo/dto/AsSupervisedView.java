package com.duotodo.dto;

/**
 * 我作为**被监督者**的关系项。
 *
 * @param supervisorId       监督者 id
 * @param supervisorNickname 监督者昵称
 * @param supervisorAvatarUrl 监督者头像（绝对地址）
 * @param currentGoal        我的当前目标；链断过时为 null
 * @param itemTotal          当前目标清单项数（首页卡片显示「2/5」）
 * @param itemDone           已完成项数
 * @param unreadNoteCount    这条目标上"对方写给我、我还没读"的留言数
 */
public record AsSupervisedView(Long supervisorId, String supervisorNickname, String supervisorAvatarUrl,
                               GoalView currentGoal, int itemTotal, int itemDone, long unreadNoteCount,
                               int streakCount, java.time.LocalDateTime immunityExpiresAt) {
}
