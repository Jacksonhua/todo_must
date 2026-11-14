package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.GoalView;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 目标链上的目标：查询、补建。
 */
@Service
@RequiredArgsConstructor
public class GoalService {

    private final GoalMapper goalMapper;
    private final RelationMapper relationMapper;
    private final Clock clock;

    /**
     * 这条关系当前的进行中目标。链断过时没有进行中的目标，返回 {@code null}。
     */
    public GoalView currentGoalView(Long supervisedId, Long supervisorId) {
        List<Goal> goals = goalMapper.selectList(Wrappers.<Goal>lambdaQuery()
                .eq(Goal::getSupervisedId, supervisedId)
                .eq(Goal::getSupervisorId, supervisorId)
                .eq(Goal::getStatus, GoalStatus.ACTIVE));
        return goals.isEmpty() ? null : GoalView.from(goals.get(0));
    }

    /**
     * 查当前目标。段内双方都能看。
     */
    public GoalView currentGoal(Long userId, Long supervisedId, Long supervisorId) {
        requireMembership(userId, supervisedId, supervisorId);
        return currentGoalView(supervisedId, supervisorId);
    }

    /**
     * 补建一个目标 —— 只在这条链**没有**进行中的目标时可用（链断过之后回来接着定）。
     *
     * <p>只有目标的归属人（被监督者）能定自己的目标。
     */
    @Transactional(rollbackFor = Exception.class)
    public GoalView createGoal(Long userId, Long supervisedId, Long supervisorId, String title) {
        Relation relation = relationMapper.selectByPair(supervisedId, supervisorId);
        if (relation == null) {
            throw new BusinessException(ErrorCode.RELATION_NOT_FOUND);
        }
        if (relation.getStatus() != RelationStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.RELATION_DISSOLVED);
        }
        if (!userId.equals(supervisedId)) {
            throw new BusinessException(ErrorCode.NOT_GOAL_OWNER);
        }
        if (currentGoalView(supervisedId, supervisorId) != null) {
            throw new BusinessException(ErrorCode.GOAL_ALREADY_EXISTS);
        }

        Goal goal = new Goal();
        goal.setSupervisedId(supervisedId);
        goal.setSupervisorId(supervisorId);
        goal.setTitle(title);
        goal.setDueDate(LocalDate.now(clock));
        goal.setStatus(GoalStatus.ACTIVE);
        goalMapper.insert(goal);
        return GoalView.from(goal);
    }

    /**
     * 段内双方都能看这条关系。
     */
    private void requireMembership(Long userId, Long supervisedId, Long supervisorId) {
        if (!userId.equals(supervisedId) && !userId.equals(supervisorId)) {
            throw new BusinessException(ErrorCode.NOT_RELATION_MEMBER);
        }
    }
}
