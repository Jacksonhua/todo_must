package com.duotodo.dto;

import com.duotodo.entity.EventType;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 关系时间线上的一条事件。
 *
 * @param id          事件 id
 * @param type        事件类型
 * @param goalTitle   目标内容
 * @param note        打卡心得
 * @param completedAt 打卡时间
 * @param createdAt   事件发生时间
 * @param confirmedAt 确认时间
 * @param comments    该事件下的评论
 */
public record RelationEventView(Long id, EventType type, String goalTitle, String note,
                                LocalDateTime completedAt, LocalDateTime createdAt,
                                LocalDateTime confirmedAt, List<CommentView> comments) {
}
