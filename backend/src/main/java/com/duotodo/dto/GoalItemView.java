package com.duotodo.dto;

import com.duotodo.entity.GoalItem;

/**
 * 一条子任务的视图。
 *
 * @param id          子任务 id
 * @param title       内容（≤20 字）
 * @param important   重要
 * @param urgent      紧急
 * @param repeatDaily 每天重复（打卡时复制到明天）
 * @param done        是否已完成
 */
public record GoalItemView(Long id, String title, boolean important, boolean urgent,
                            boolean repeatDaily, boolean done) {

    public static GoalItemView from(GoalItem item) {
        return new GoalItemView(
                item.getId(),
                item.getTitle(),
                Boolean.TRUE.equals(item.getImportant()),
                Boolean.TRUE.equals(item.getUrgent()),
                Boolean.TRUE.equals(item.getRepeatDaily()),
                Boolean.TRUE.equals(item.getDone()));
    }
}
