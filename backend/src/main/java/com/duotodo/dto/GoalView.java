package com.duotodo.dto;

import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import java.time.LocalDate;

/**
 * 目标视图。
 *
 * @param id      目标 id
 * @param title   目标内容
 * @param dueDate 到期日
 * @param status  状态
 */
public record GoalView(Long id, String title, LocalDate dueDate, GoalStatus status) {

    public static GoalView from(Goal goal) {
        return new GoalView(goal.getId(), goal.getTitle(), goal.getDueDate(), goal.getStatus());
    }
}
