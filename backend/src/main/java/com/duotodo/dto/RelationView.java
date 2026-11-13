package com.duotodo.dto;

import com.duotodo.entity.RelationStatus;

/**
 * 关系视图。
 *
 * @param supervisedId   被监督者
 * @param supervisorId   监督者
 * @param status         关系状态
 * @param remainingCount 监督者剩余的推送次数
 * @param initialGoal    随关系一起创建的初始目标
 */
public record RelationView(Long supervisedId, Long supervisorId, RelationStatus status,
                           Integer remainingCount, GoalView initialGoal) {
}
