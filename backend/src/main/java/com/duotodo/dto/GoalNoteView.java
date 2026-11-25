package com.duotodo.dto;

import com.duotodo.entity.GoalNote;
import java.time.LocalDateTime;

/**
 * 一条留言的视图。
 *
 * @param id      留言 id
 * @param mine    是不是当前用户写的（前端决定气泡左右）
 * @param content 内容
 * @param createdAt 时间
 */
public record GoalNoteView(Long id, boolean mine, String content, LocalDateTime createdAt) {

    public static GoalNoteView of(GoalNote note, Long viewerId) {
        return new GoalNoteView(note.getId(), note.getAuthorId().equals(viewerId),
                note.getContent(), note.getCreatedAt());
    }
}
