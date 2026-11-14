package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.AsSupervisedView;
import com.duotodo.dto.AsSupervisorView;
import com.duotodo.dto.GoalView;
import com.duotodo.dto.MyRelationsView;
import com.duotodo.dto.RelationView;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Invitation;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.InvitationMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.SysUserMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 关系：建立、额度、查询。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationService {

    /** 监督者接受邀请后拿到的初始额度。 */
    private static final int INITIAL_QUOTA = 1;

    private static final String DEFAULT_NICKNAME = "微信用户";

    private final InvitationMapper invitationMapper;
    private final RelationMapper relationMapper;
    private final GoalMapper goalMapper;
    private final CompletionMapper completionMapper;
    private final EventMapper eventMapper;
    private final SysUserMapper sysUserMapper;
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
     * 我参与的所有关系 —— 首页数据源。
     *
     * <p>分两组是因为两组里"对方"的身份相反：
     * 作为被监督者时对方是监督者，作为监督者时对方是被监督者。
     */
    public MyRelationsView listMyRelations(Long userId) {
        List<Relation> supervisedRelations = relationMapper.selectBySupervisedId(userId, RelationStatus.ACTIVE);
        List<Relation> supervisorRelations = relationMapper.selectBySupervisorId(userId, RelationStatus.ACTIVE);

        Set<Long> counterpartIds = new HashSet<>();
        supervisedRelations.forEach(relation -> counterpartIds.add(relation.getSupervisorId()));
        supervisorRelations.forEach(relation -> counterpartIds.add(relation.getSupervisedId()));
        Map<Long, SysUser> profiles = loadProfiles(counterpartIds);

        List<AsSupervisedView> asSupervised = supervisedRelations.stream()
                .map(relation -> new AsSupervisedView(
                        relation.getSupervisorId(),
                        nicknameOf(profiles.get(relation.getSupervisorId())),
                        avatarOf(profiles.get(relation.getSupervisorId())),
                        currentGoalView(relation.getSupervisedId(), relation.getSupervisorId())))
                .toList();

        List<AsSupervisorView> asSupervisor = supervisorRelations.stream()
                .map(relation -> new AsSupervisorView(
                        relation.getSupervisedId(),
                        nicknameOf(profiles.get(relation.getSupervisedId())),
                        avatarOf(profiles.get(relation.getSupervisedId())),
                        currentGoalView(relation.getSupervisedId(), relation.getSupervisorId()),
                        relation.getRemainingCount(),
                        eventMapper.countUnread(relation.getSupervisorId(), relation.getSupervisedId()),
                        daysSinceLastCheckin(relation.getSupervisedId(), relation.getSupervisorId())))
                .toList();

        return new MyRelationsView(asSupervised, asSupervisor);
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

    /**
     * 这条关系当前的进行中目标。链断过时没有进行中的目标，返回 {@code null}。
     */
    private GoalView currentGoalView(Long supervisedId, Long supervisorId) {
        List<Goal> goals = goalMapper.selectList(Wrappers.<Goal>lambdaQuery()
                .eq(Goal::getSupervisedId, supervisedId)
                .eq(Goal::getSupervisorId, supervisorId)
                .eq(Goal::getStatus, GoalStatus.ACTIVE));
        return goals.isEmpty() ? null : GoalView.from(goals.get(0));
    }

    /**
     * 对方最后一次打卡的距今天数。从未打过卡返回 {@code null}。
     */
    private Integer daysSinceLastCheckin(Long supervisedId, Long supervisorId) {
        LocalDateTime lastCompletedAt = completionMapper.selectLastCompletedAt(supervisedId, supervisorId);
        if (lastCompletedAt == null) {
            return null;
        }
        return (int) ChronoUnit.DAYS.between(lastCompletedAt.toLocalDate(), LocalDate.now(clock));
    }

    private Map<Long, SysUser> loadProfiles(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return sysUserMapper.selectList(Wrappers.<SysUser>lambdaQuery().in(SysUser::getId, ids))
                .stream()
                .collect(Collectors.toMap(SysUser::getId, user -> user));
    }

    private String nicknameOf(SysUser user) {
        return user == null || user.getNickname() == null ? DEFAULT_NICKNAME : user.getNickname();
    }

    private String avatarOf(SysUser user) {
        return user == null || user.getAvatarUrl() == null ? "" : user.getAvatarUrl();
    }
}
