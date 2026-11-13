package com.duotodo.service;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.GoalView;
import com.duotodo.dto.RelationView;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Invitation;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.InvitationMapper;
import com.duotodo.mapper.RelationMapper;
import java.time.Clock;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 关系：建立、额度。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationService {

    /** 监督者接受邀请后拿到的初始额度。 */
    private static final int INITIAL_QUOTA = 1;

    private final InvitationMapper invitationMapper;
    private final RelationMapper relationMapper;
    private final GoalMapper goalMapper;
    private final InvitationService invitationService;
    private final Clock clock;

    /**
     * 接受邀请：建立关系 + 创建初始目标 + 授予监督者一份初始额度。
     *
     * <p>整个动作在一个事务里：任何一步失败，关系、目标、邀请码的占用一起回滚。
     */
    @Transactional(rollbackFor = Exception.class)
    public RelationView accept(Long supervisorId, String code, boolean granted) {
        Invitation invitation = invitationService.loadUsable(code);
        if (invitation.getSupervisedId().equals(supervisorId)) {
            throw new BusinessException(ErrorCode.CANNOT_SUPERVISE_SELF);
        }

        // 先原子占用邀请码：并发点"接受"时只有一个人能抢到
        if (invitationMapper.markUsed(code, supervisorId) == 0) {
            throw new BusinessException(ErrorCode.INVITATION_ALREADY_USED);
        }

        Relation relation = new Relation();
        relation.setSupervisedId(invitation.getSupervisedId());
        relation.setSupervisorId(supervisorId);
        relation.setStatus(RelationStatus.ACTIVE);
        relation.setRemainingCount(granted ? INITIAL_QUOTA : 0);
        try {
            relationMapper.insert(relation);
        } catch (DuplicateKeyException ex) {
            // 同一对人之间已经有过关系了
            throw new BusinessException(ErrorCode.RELATION_ALREADY_EXISTS);
        }

        Goal initialGoal = createInitialGoal(invitation, supervisorId);

        return new RelationView(
                relation.getSupervisedId(),
                relation.getSupervisorId(),
                relation.getStatus(),
                relation.getRemainingCount(),
                GoalView.from(initialGoal));
    }

    /**
     * 创建初始目标：内容来自邀请，到期日是今天。
     */
    private Goal createInitialGoal(Invitation invitation, Long supervisorId) {
        Goal goal = new Goal();
        goal.setSupervisedId(invitation.getSupervisedId());
        goal.setSupervisorId(supervisorId);
        goal.setTitle(invitation.getGoalTitle());
        goal.setDueDate(LocalDate.now(clock));
        goal.setStatus(GoalStatus.ACTIVE);
        goalMapper.insert(goal);
        return goal;
    }
}
