package com.duotodo.dto;

import com.duotodo.entity.EventType;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 事件详情。
 *
 * @param id                  事件 id
 * @param type                事件类型
 * @param goalTitle           目标内容
 * @param note                打卡心得（只有「完成」事件有）
 * @param completedAt         打卡时间
 * @param createdAt           事件发生时间
 * @param readAt              已读时间
 * @param confirmedAt         确认时间
 * @param supervisedNickname  被监督者昵称
 * @param supervisedAvatarUrl 被监督者头像
 * @param comments            评论列表（按时间正序）
 * @param canInteract         当前用户能不能评论/确认（只有监督者能）
 */
public record EventDetailView(Long id, EventType type, String goalTitle, String note,
                              LocalDateTime completedAt, LocalDateTime createdAt,
                              LocalDateTime readAt, LocalDateTime confirmedAt,
                              String supervisedNickname, String supervisedAvatarUrl,
                              List<CommentView> comments, boolean canInteract) {
}
