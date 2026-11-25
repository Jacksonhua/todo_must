package com.duotodo.service;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.mapper.GoalMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 取目标 + 校验权限。**唯一一份**，别在别处再写一遍。
 *
 * <p>为什么单独抽出来：目标的权限判断有两个变体（本人可写、段内双方可看），
 * 而"写清单"和"打卡"是两个 Service。如果各自复制一份，
 * 迟早出现"打卡校验了归属、勾选没校验"这种缝。
 */
@Component
@RequiredArgsConstructor
public class GoalAccess {

    private final GoalMapper goalMapper;

    /**
     * 取一条**属于自己的、进行中**的目标。写操作（打卡、改清单、勾选）都用这个。
     */
    public Goal requireOwnedActive(Long userId, Long goalId) {
        Goal goal = goalMapper.selectById(goalId);
        if (goal == null) {
            throw new BusinessException(ErrorCode.GOAL_NOT_FOUND);
        }
        if (!goal.getSupervisedId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_GOAL_OWNER);
        }
        if (goal.getStatus() != GoalStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.GOAL_ALREADY_COMPLETED);
        }
        return goal;
    }

    /**
     * 取一条**段内可见**的目标。监督者要看对方的目标详情，所以不能只放本人。
     */
    public Goal requireMember(Long userId, Long goalId) {
        Goal goal = goalMapper.selectById(goalId);
        if (goal == null) {
            throw new BusinessException(ErrorCode.GOAL_NOT_FOUND);
        }
        if (!userId.equals(goal.getSupervisedId()) && !userId.equals(goal.getSupervisorId())) {
            throw new BusinessException(ErrorCode.NOT_RELATION_MEMBER);
        }
        return goal;
    }
}
