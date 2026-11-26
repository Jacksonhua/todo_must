package com.duotodo.dto;

import com.duotodo.entity.GoalNote;
import java.time.LocalDateTime;

/**
 * 一条留言的视图。
 *
 * @param id        留言 id
 * @param mine      是不是当前用户写的（前端决定气泡左右）
 * @param content   内容
 * @param createdAt 时间
 * @param readAt    对方读过的时刻；为空 = 未读。仅 mine=true 时前端展示
 */
public record GoalNoteView(Long id, boolean mine, String content,
                           LocalDateTime createdAt, LocalDateTime readAt) {

    public static GoalNoteView of(GoalNote note, Long viewerId) {
        return new GoalNoteView(note.getId(), note.getAuthorId().equals(viewerId),
                note.getContent(), note.getCreatedAt(), note.getReadAt());
    }
}
