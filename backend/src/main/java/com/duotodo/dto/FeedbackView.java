package com.duotodo.dto;

import com.duotodo.entity.EventType;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 被监督者收到的一条「对方回应」。
 *
 * <p>只在监督者**评论或确认**过的事件上出现 —— 自己打卡这件事不需要通知自己。
 *
 * @param id                  事件 id
 * @param type                事件类型
 * @param goalTitle           目标内容
 * @param createdAt           事件发生时间
 * @param confirmedAt         监督者确认时间（可能为空：只评论没确认）
 * @param supervisedReadAt    被监督者的已读时间；null = 未读
 * @param supervisorNickname  监督者昵称
 * @param supervisorAvatarUrl 监督者头像
 * @param comments            监督者的评论（按时间正序）
 */
public record FeedbackView(Long id, EventType type, String goalTitle,
                           LocalDateTime createdAt, LocalDateTime confirmedAt,
                           LocalDateTime supervisedReadAt,
                           String supervisorNickname, String supervisorAvatarUrl,
                           List<CommentView> comments) {
}
