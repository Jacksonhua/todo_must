package com.duotodo.dto;

import com.duotodo.entity.EventType;
import java.time.LocalDateTime;

/**
 * 收件箱里的一条事件摘要。
 *
 * @param id                  事件 id
 * @param type                事件类型
 * @param goalTitle           目标内容
 * @param note                打卡心得（只有「完成」事件有）
 * @param createdAt           事件发生时间
 * @param readAt              已读时间；null = 未读
 * @param confirmedAt         确认时间；null = 还没确认
 * @param supervisedNickname  被监督者昵称
 * @param supervisedAvatarUrl 被监督者头像
 * @param goalCompletedAt     这条目标最终被完成的时刻；null = 没完成
 *                            （「未完成」事件如果有值，说明 21:00 之后补上了）
 * @param lateCompletion      完成事件是否是补打卡（完成时刻晚于到期日 21:00）
 */
public record EventSummaryView(Long id, EventType type, String goalTitle, String note,
                               LocalDateTime createdAt, LocalDateTime readAt, LocalDateTime confirmedAt,
                               String supervisedNickname, String supervisedAvatarUrl,
                               LocalDateTime goalCompletedAt, boolean lateCompletion) {
}
