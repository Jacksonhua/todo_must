package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.mapper.GoalMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class GoalAccessTest {

    private static final Long OWNER = 7L;
    private static final Long SUPERVISOR = 9L;
    private static final Long STRANGER = 99L;
    private static final Long GOAL_ID = 100L;

    @Mock
    private GoalMapper goalMapper;

    @InjectMocks
    private GoalAccess goalAccess;

    @Test
    @DisplayName("本人的进行中目标：可以拿到")
    void ownedActiveIsReturned() {
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal(GoalStatus.ACTIVE));

        assertThat(goalAccess.requireOwnedActive(OWNER, GOAL_ID).getId()).isEqualTo(GOAL_ID);
    }

    @Test
    @DisplayName("目标不存在 → 40402")
    void missingGoal() {
        when(goalMapper.selectById(GOAL_ID)).thenReturn(null);

        assertThatThrownBy(() -> goalAccess.requireOwnedActive(OWNER, GOAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_NOT_FOUND);
    }

    @Test
    @DisplayName("不是归属人（监督者也不行）→ 40302")
    void notOwner() {
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal(GoalStatus.ACTIVE));

        assertThatThrownBy(() -> goalAccess.requireOwnedActive(SUPERVISOR, GOAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_GOAL_OWNER);
    }

    @Test
    @DisplayName("已完成的目标不能再写 → 40901")
    void notActive() {
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal(GoalStatus.COMPLETED));

        assertThatThrownBy(() -> goalAccess.requireOwnedActive(OWNER, GOAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ALREADY_COMPLETED);
    }

    @Test
    @DisplayName("段内可见：监督者也能读")
    void memberCanRead() {
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal(GoalStatus.ACTIVE));

        assertThat(goalAccess.requireMember(SUPERVISOR, GOAL_ID).getId()).isEqualTo(GOAL_ID);
        assertThat(goalAccess.requireMember(OWNER, GOAL_ID).getId()).isEqualTo(GOAL_ID);
    }

    @Test
    @DisplayName("段外的人读不到 → 40301")
    void strangerCannotRead() {
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal(GoalStatus.ACTIVE));

        assertThatThrownBy(() -> goalAccess.requireMember(STRANGER, GOAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);
    }

    @Test
    @DisplayName("读不到的目标 → 40402")
    void memberMissingGoal() {
        when(goalMapper.selectById(GOAL_ID)).thenReturn(null);

        assertThatThrownBy(() -> goalAccess.requireMember(OWNER, GOAL_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_NOT_FOUND);
    }

    private Goal goal(GoalStatus status) {
        Goal goal = new Goal();
        goal.setId(GOAL_ID);
        goal.setSupervisedId(OWNER);
        goal.setSupervisorId(SUPERVISOR);
        goal.setTitle("背单词");
        goal.setStatus(status);
        return goal;
    }
}
