package com.duotodo.dto;

/**
 * 我作为**监督者**的关系项。
 *
 * <p>{@code supervisorId} 就是当前用户自己 —— 看着冗余，但前端拼"看动态"的链接时
 * 需要完整的有序对 {@code (supervisedId, supervisorId)}，不给它就得靠前端全局状态补，
 * 反而更容易错。
 *
 * @param supervisedId         被监督者 id
 * @param supervisorId         监督者 id（= 当前用户）
 * @param supervisedNickname   被监督者昵称
 * @param supervisedAvatarUrl  被监督者头像（绝对地址）
 * @param currentGoal          对方的当前目标；链断过时为 null
 * @param remainingCount       我剩余的推送次数
 * @param unreadCount          我还没读的事件数（首页红点）
 * @param daysSinceLastCheckin 对方最后一次打卡的距今天数；**从未打过卡时为 null**
 * @param itemTotal            对方当前目标的清单项数
 * @param itemDone             对方已勾选的项数（只读进度，监督者不能勾）
 * @param unreadNoteCount      这条目标上"对方写给我、我还没读"的留言数
 */
public record AsSupervisorView(Long supervisedId, Long supervisorId, String supervisedNickname,
                                String supervisedAvatarUrl, GoalView currentGoal, Integer remainingCount,
                                long unreadCount, Integer daysSinceLastCheckin,
                                int itemTotal, int itemDone, long unreadNoteCount,
                                int streakCount, java.time.LocalDateTime immunityExpiresAt) {
}
