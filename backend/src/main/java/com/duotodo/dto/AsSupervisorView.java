package com.duotodo.dto;

/**
 * 我作为**监督者**的关系项。
 *
 * @param supervisedId         被监督者 id
 * @param supervisedNickname   被监督者昵称
 * @param supervisedAvatarUrl  被监督者头像
 * @param currentGoal          对方的当前目标；链断过时为 null
 * @param remainingCount       我剩余的推送次数
 * @param unreadCount          我还没读的事件数（首页红点）
 * @param daysSinceLastCheckin 对方最后一次打卡的距今天数；**从未打过卡时为 null**
 */
public record AsSupervisorView(Long supervisedId, String supervisedNickname, String supervisedAvatarUrl,
                                GoalView currentGoal, Integer remainingCount, long unreadCount,
                                Integer daysSinceLastCheckin) {
}
