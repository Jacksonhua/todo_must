package com.duotodo.dto;

/**
 * 收件箱角标：两边的"有事"合并成一个数字。
 *
 * @param pendingCount        我作为监督者、还没确认的待处理事件数
 *                            （已确认的不算；21:00 被补打卡结案的也不算）
 * @param feedbackUnreadCount 我作为被监督者、还没看的「对方回应」数
 */
public record BadgeView(int pendingCount, int feedbackUnreadCount) {
}
