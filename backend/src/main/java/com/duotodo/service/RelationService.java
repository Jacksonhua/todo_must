package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.PushTemplate;
import com.duotodo.domain.EventRaised;
import com.duotodo.dto.AsSupervisedView;
import com.duotodo.dto.AsSupervisorView;
import com.duotodo.dto.BrokenRelationView;
import com.duotodo.dto.GoalView;
import com.duotodo.dto.ItemProgress;
import com.duotodo.dto.MyRelationsView;
import com.duotodo.dto.RelationView;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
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
import com.duotodo.mapper.UserPushQuotaMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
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

    private static final String DEFAULT_NICKNAME = "微信用户";

    private final InvitationMapper invitationMapper;
    private final RelationMapper relationMapper;
    private final UserPushQuotaMapper userPushQuotaMapper;
    private final GoalMapper goalMapper;
    private final CompletionMapper completionMapper;
    private final EventMapper eventMapper;
    private final SysUserMapper sysUserMapper;
    private final InvitationService invitationService;
    private final GoalService goalService;
    private final GoalItemService goalItemService;
    private final GoalNoteService goalNoteService;
    private final AvatarUrlResolver avatarUrlResolver;
    private final AppProperties appProperties;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * 接受邀请：建立关系 + 创建初始目标 + 按授权给监督者加额度。
     *
     * <p>整个动作在一个事务里：任何一步失败，关系、目标、邀请码的占用、额度一起回滚。
     *
     * <p>两个模板分开授权：用户可能开了日常、没开断卡。{@code false} 也能建立关系，
     * 只是对应的额度不加（降级站内）。
     */
    @Transactional(rollbackFor = Exception.class)
    public RelationView accept(Long supervisorId, String code, boolean grantedDaily, boolean grantedBreak) {
        Invitation invitation = invitationService.load(code);

        // 同一个监督者重复点接受（页面还没跳走、或直接重放请求）：关系还在就返回现状，
        // 不再加额度、不再建目标、不再发事件 —— 幂等靠这里，不靠先查后写。
        if (invitation.getUsedBy() != null) {
            if (invitation.getUsedBy().equals(supervisorId)) {
                Relation active = relationMapper.selectByPair(
                        invitation.getSupervisedId(), supervisorId, RelationStatus.ACTIVE);
                if (active != null) {
                    return existingRelationView(active);
                }
                throw new BusinessException(ErrorCode.INVITATION_RELATION_ENDED);
            }
            throw new BusinessException(ErrorCode.INVITATION_ALREADY_USED);
        }
        invitationService.requireUsable(invitation);

        if (invitation.getSupervisedId().equals(supervisorId)) {
            throw new BusinessException(ErrorCode.CANNOT_SUPERVISE_SELF);
        }

        // 同一对同时只能有一段在跑：断卡或解散之后才能重新接受（那是新的一段）
        Relation active = relationMapper.selectByPair(
                invitation.getSupervisedId(), supervisorId, RelationStatus.ACTIVE);
        if (active != null) {
            throw new BusinessException(ErrorCode.RELATION_ALREADY_EXISTS);
        }

        // 先原子占用邀请码：并发点"接受"时只有一个人能抢到
        if (invitationMapper.markUsed(code, supervisorId) == 0) {
            throw new BusinessException(ErrorCode.INVITATION_ALREADY_USED);
        }

        Relation relation = new Relation();
        relation.setSupervisedId(invitation.getSupervisedId());
        relation.setSupervisorId(supervisorId);
        // 第几段：断卡/解散后重新接受就是 MAX(generation) + 1，第一次是 1
        relation.setGeneration(relationMapper.nextGeneration(invitation.getSupervisedId(), supervisorId));
        relation.setStatus(RelationStatus.ACTIVE);
        relation.setStreakCount(0);
        relation.setConsecutivePostpones(0);
        // 每段新关系送一张豁免：覆盖最脆弱的前 6 天，一次失误不至于立刻归零
        relation.setImmunityExpiresAt(LocalDateTime.now(clock)
                .plusDays(appProperties.getContract().getImmunityDays()));
        try {
            relationMapper.insert(relation);
        } catch (DuplicateKeyException ex) {
            // 同一对人之间已经有过关系了
            throw new BusinessException(ErrorCode.RELATION_ALREADY_EXISTS);
        }

        grantQuota(supervisorId, grantedDaily, grantedBreak);

        Goal initialGoal = createInitialGoal(invitation, supervisorId, relation.getId());
        announceAccepted(invitation.getSupervisedId(), supervisorId, initialGoal);

        return new RelationView(
                relation.getSupervisedId(),
                relation.getSupervisorId(),
                relation.getStatus(),
                userPushQuotaMapper.countOrZero(supervisorId, PushTemplate.DAILY),
                GoalView.from(initialGoal));
    }

    /**
     * 已经建立过关系时返回的视图：现查当前目标，不假设它还是接受邀请时那一条。
     */
    private RelationView existingRelationView(Relation relation) {
        return new RelationView(
                relation.getSupervisedId(),
                relation.getSupervisorId(),
                relation.getStatus(),
                userPushQuotaMapper.countOrZero(relation.getSupervisorId(), PushTemplate.DAILY),
                goalService.currentGoalView(relation.getSupervisedId(), relation.getSupervisorId()));
    }

    /**
     * 给被监督者写一条「已接受」并推送。
     *
     * <p>这是通知矩阵里唯一一条纯告知 —— 收件人没有要处理的事，只是知道对方答应了。
     * 收件人是**被监督者**：额度从他的 daily 池里扣，扣不到就只留站内。
     */
    private void announceAccepted(Long supervisedId, Long supervisorId, Goal initialGoal) {
        Event event = new Event();
        event.setSupervisedId(supervisedId);
        event.setSupervisorId(supervisorId);
        event.setReceiverId(supervisedId);
        event.setType(EventType.INVITATION_ACCEPTED);
        event.setGoalId(initialGoal.getId());
        event.setRelationId(initialGoal.getRelationId());
        event.setPushed(false);
        eventMapper.insert(event);

        eventPublisher.publishEvent(new EventRaised(event.getId(), supervisedId, supervisorId,
                supervisedId, EventType.INVITATION_ACCEPTED, initialGoal.getId(), PushTemplate.DAILY));
    }

    /**
     * 按授权结果给用户加额度：一次点击可以同时申请两个模板，所以分开加。
     */
    private void grantQuota(Long userId, boolean grantedDaily, boolean grantedBreak) {
        if (grantedDaily) {
            userPushQuotaMapper.increment(userId, PushTemplate.DAILY.getKey());
        }
        if (grantedBreak) {
            userPushQuotaMapper.increment(userId, PushTemplate.BREAK.getKey());
        }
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

        // 先把两边当前目标都取出来，再**一条 SQL** 拿齐进度 —— 不能在 map 里逐条查
        Map<Long, GoalView> currentGoals = new HashMap<>();
        supervisedRelations.forEach(relation -> currentGoals.put(
                relation.getSupervisorId(),
                goalService.currentGoalView(relation.getSupervisedId(), relation.getSupervisorId())));
        supervisorRelations.forEach(relation -> currentGoals.put(
                relation.getSupervisedId(),
                goalService.currentGoalView(relation.getSupervisedId(), relation.getSupervisorId())));

        Set<Long> goalIds = currentGoals.values().stream()
                .filter(Objects::nonNull)
                .map(GoalView::id)
                .collect(Collectors.toSet());
        Map<Long, ItemProgress> progress = goalItemService.progress(goalIds);
        Map<Long, Long> unreadNotes = goalNoteService.unreadCounts(goalIds, userId);

        // 额度是按用户记的，一次查完 —— 不能每条关系查一次
        int myDailyQuota = userPushQuotaMapper.countOrZero(userId, PushTemplate.DAILY);

        List<AsSupervisedView> asSupervised = supervisedRelations.stream()
                .map(relation -> {
                    GoalView goal = currentGoals.get(relation.getSupervisorId());
                    ItemProgress p = progressOf(progress, goal);
                    return new AsSupervisedView(
                            relation.getSupervisorId(),
                            nicknameOf(profiles.get(relation.getSupervisorId())),
                            avatarOf(profiles.get(relation.getSupervisorId())),
                            goal, p.total(), p.done(), unreadNotes.getOrDefault(goalIdOf(goal), 0L),
                            relation.getStreakCount(), relation.getImmunityExpiresAt());
                })
                .toList();

        List<AsSupervisorView> asSupervisor = supervisorRelations.stream()
                .map(relation -> {
                    GoalView goal = currentGoals.get(relation.getSupervisedId());
                    ItemProgress p = progressOf(progress, goal);
                    return new AsSupervisorView(
                            relation.getSupervisedId(),
                            relation.getSupervisorId(),
                            nicknameOf(profiles.get(relation.getSupervisedId())),
                            avatarOf(profiles.get(relation.getSupervisedId())),
                            goal,
                            // 额度属于「我」这个用户，不随关系走：几条关系共用同一个 daily 池
                            myDailyQuota,
                            eventMapper.countUnread(relation.getSupervisorId(), relation.getSupervisedId()),
                            daysSinceLastCheckin(relation.getSupervisedId(), relation.getSupervisorId()),
                            p.total(), p.done(), unreadNotes.getOrDefault(goalIdOf(goal), 0L),
                            relation.getStreakCount(), relation.getImmunityExpiresAt());
                })
                .toList();

        List<BrokenRelationView> broken = brokenRelations(userId, profiles);

        return new MyRelationsView(asSupervised, asSupervisor, broken);
    }

    /**
     * 断卡的关系：只读卡片，让用户知道「为什么会消失」。
     *
     * <p>只查 `BROKEN`，不含手动解散 —— 解散是主动行为，用户知道发生了什么；
     * 断卡是系统判的，必须解释。
     */
    private List<BrokenRelationView> brokenRelations(Long userId, Map<Long, SysUser> profiles) {
        List<Relation> broken = relationMapper.selectByStatusForUser(userId, RelationStatus.BROKEN);
        if (broken.isEmpty()) {
            return List.of();
        }
        // 对方的资料可能不在上面那批里（断卡的关系不参与 ACTIVE 查询）
        Set<Long> counterpartIds = broken.stream()
                .map(relation -> relation.getSupervisedId().equals(userId)
                        ? relation.getSupervisorId() : relation.getSupervisedId())
                .collect(Collectors.toSet());
        Map<Long, SysUser> brokenProfiles = loadProfiles(counterpartIds);

        return broken.stream()
                .map(relation -> {
                    boolean iAmSupervised = relation.getSupervisedId().equals(userId);
                    Long counterpartId = iAmSupervised ? relation.getSupervisorId() : relation.getSupervisedId();
                    SysUser counterpart = brokenProfiles.get(counterpartId);
                    return new BrokenRelationView(
                            relation.getSupervisedId(),
                            relation.getSupervisorId(),
                            nicknameOf(counterpart),
                            avatarOf(counterpart),
                            iAmSupervised,
                            relation.getGeneration(),
                            relation.getStreakCount(),
                            relation.getImmunityExpiresAt());
                })
                .toList();
    }

    /** 链断了（没有当前目标）就没有进度可言，给 0/0。 */
    private ItemProgress progressOf(Map<Long, ItemProgress> progress, GoalView goal) {
        if (goal == null) {
            return new ItemProgress(null, 0, 0);
        }
        return progress.getOrDefault(goal.id(), new ItemProgress(goal.id(), 0, 0));
    }

    private Long goalIdOf(GoalView goal) {
        return goal == null ? -1L : goal.id();
    }

    /**
     * 解散关系 / 停止监督。任一方都可以调用。
     *
     * <p>链上还在进行中的目标必须终止 —— 但**历史事件与打卡记录保留**：
     * 那是可回看的记录，不是垃圾。
     *
     * <p>额度**不清零**：它是用户自己的微信授权，不属于某条关系（ADR-0006）。
     */
    @Transactional(rollbackFor = Exception.class)
    public void dissolve(Long userId, Long supervisedId, Long supervisorId) {
        Relation relation = relationMapper.selectLatestByPair(supervisedId, supervisorId);
        if (relation == null) {
            throw new BusinessException(ErrorCode.RELATION_NOT_FOUND);
        }
        if (!relation.getSupervisedId().equals(userId) && !relation.getSupervisorId().equals(userId)) {
            throw new BusinessException(ErrorCode.NOT_RELATION_MEMBER);
        }
        if (relation.getStatus() != RelationStatus.ACTIVE) {
            throw new BusinessException(ErrorCode.RELATION_DISSOLVED);
        }

        relationMapper.dissolve(supervisedId, supervisorId, RelationStatus.DISSOLVED,
                RelationStatus.ACTIVE);

        // 终止这条链上还在进行中的目标。
        // 用「实体带值 + wrapper 只带条件」而不是 wrapper.set(...)：
        // set() 会立刻解析列名，依赖 MyBatis-Plus 的 TableInfo 缓存，
        // 单元测试里没有那个缓存会直接抛错。
        Goal terminated = new Goal();
        terminated.setStatus(GoalStatus.TERMINATED);
        goalMapper.update(terminated, Wrappers.<Goal>lambdaUpdate()
                .eq(Goal::getSupervisedId, supervisedId)
                .eq(Goal::getSupervisorId, supervisorId)
                .eq(Goal::getStatus, GoalStatus.ACTIVE));
    }

    /**
     * 创建初始目标：内容来自邀请，到期日是今天。
     *
     * <p>邀请时填的清单也一起展开 —— 那正是"我要做的事"最原始的表述。
     */
    private Goal createInitialGoal(Invitation invitation, Long supervisorId, Long relationId) {
        Goal goal = new Goal();
        goal.setRelationId(relationId);
        goal.setSupervisedId(invitation.getSupervisedId());
        goal.setSupervisorId(supervisorId);
        goal.setTitle(invitation.getGoalTitle());
        goal.setDueDate(LocalDate.now(clock));
        goal.setStatus(GoalStatus.ACTIVE);
        goalMapper.insert(goal);

        goalItemService.createAll(goal.getId(), invitationService.itemsOf(invitation));
        return goal;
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
        return user == null ? "" : avatarUrlResolver.toAbsolute(user.getAvatarUrl());
    }
}
