package com.duotodo.dto;

/**
 * 打卡结果。
 *
 * @param completionId 打卡记录 id
 * @param nextGoal     接上的下一个目标
 */
public record CompleteGoalView(Long completionId, GoalView nextGoal) {
}
