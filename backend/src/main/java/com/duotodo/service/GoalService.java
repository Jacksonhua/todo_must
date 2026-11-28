package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.PushTemplate;
import com.duotodo.domain.DueDatePolicy;
import com.duotodo.domain.EventRaised;
import com.duotodo.dto.CompleteGoalView;
import com.duotodo.dto.GoalDetailView;
import com.duotodo.dto.GoalItemView;
import com.duotodo.dto.GoalView;
import com.duotodo.entity.Completion;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 目标链上的目标：查询、补建、打卡。
 */
@Service
@RequiredArgsConstructor
public class GoalService {

    private final GoalMapper goalMapper;
    private final RelationMapper relationMapper;
    private final UserPushQuotaMapper userPushQuotaMapper;
    private final CompletionMapper completionMapper;
    private final EventMapper eventMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final GoalAccess goalAccess;
    private final GoalItemService goalItemService;
    private final GoalNoteService goalNoteService;
    private final Clock clock;

    /**
     * 打卡：完成当前目标，**同时**接上下一个目标，并产生一次「完成」事件。
     *
     * <p>这是一个原子动作 —— 链条不可断是产品成立的前提。
     * 下一条目标的到期日由 {@link DueDatePolicy} 决定，客户端没有资格决定日期。
     *
     * <p>本方法只负责写数据；推送由 T-009 在**事务提交后**做。
     */
    @Transactional(rollbackFor = Exception.class)
    public CompleteGoalView complete(Long userId, Long goalId, String note, String nextTitle,
                                     boolean grantedDaily) {
        if (nextTitle == null || nextTitle.isBlank()) {
            // 链不可断：没有下一个目标就不算一次完整的打卡
            throw new BusinessException(ErrorCode.NEXT_GOAL_REQUIRED);
        }

        Goal goal = goalAccess.requireOwnedActive(userId, goalId);

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();

        // 只能打**今天的**卡。今天打完卡之后，当前目标就是明天那一条；
        // 不拦的话用户能在同一天里连着打卡，把链条一路顶到后天、大后天。
        if (goal.getDueDate() != null && goal.getDueDate().isAfter(today)) {
            throw new BusinessException(ErrorCode.GOAL_NOT_DUE_YET);
        }

        // 1. 打卡记录
        Completion completion = new Completion();
        completion.setGoalId(goalId);
        completion.setNote(note == null ? "" : note);
        completion.setCompletedAt(now);
        try {
            completionMapper.insert(completion);
        } catch (DuplicateKeyException ex) {
            // 并发打卡：唯一键 uk_goal 兜底
            throw new BusinessException(ErrorCode.GOAL_ALREADY_COMPLETED);
        }

        // 2. 当前目标置为已完成（只写变化的字段）
        Goal completed = new Goal();
        completed.setId(goalId);
        completed.setStatus(GoalStatus.COMPLETED);
        completed.setCompletedAt(now);
        goalMapper.updateById(completed);

        // 3. 接上下一个目标
        Goal next = new Goal();
        // 同一条链、同一代次 —— 断卡之后才换代次
        next.setRelationId(goal.getRelationId());
        next.setSupervisedId(goal.getSupervisedId());
        next.setSupervisorId(goal.getSupervisorId());
        next.setTitle(nextTitle);
        next.setDueDate(DueDatePolicy.nextDueDate(goal.getDueDate(), today));
        next.setStatus(GoalStatus.ACTIVE);
        goalMapper.insert(next);

        // 带着「每天重复」的清单走进明天；勾选状态重置
        goalItemService.copyRepeating(goalId, next.getId());

        // 4. 产生「完成」事件；pushed 先留 false，推送在事务提交后由监听器做
        Event event = new Event();
        event.setRelationId(goal.getRelationId());
        event.setSupervisedId(goal.getSupervisedId());
        event.setSupervisorId(goal.getSupervisorId());
        // 完成打卡推给监督者：收件人就是他
        event.setReceiverId(goal.getSupervisorId());
        event.setType(EventType.COMPLETED);
        event.setGoalId(goalId);
        event.setCompletionId(completion.getId());
        event.setPushed(false);
        eventMapper.insert(event);

        // 21:00 已经推过一次「未完成」：现在补上了，那条不再需要监督者处理。
        // 只标已读，**不自动确认** —— 确认等于授权一次订阅，必须用户自己点。
        eventMapper.markMissedReadIfUnconfirmed(goalId, EventType.NOT_COMPLETED.getCode(), now);

        // 这一次点击里拿到了订阅授权：明天 21:00 的提醒推给被监督者自己
        if (grantedDaily) {
            userPushQuotaMapper.increment(goal.getSupervisedId(), PushTemplate.DAILY.getKey());
        }

        // 打卡时写的那句心得也进留言流（事件详情仍读 completion.note，兼容历史数据）
        goalNoteService.appendCheckinNote(goalId, goal.getSupervisedId(), note);

        // 在事务里发布，由监听器在【事务提交后】推送 —— 不能推了却回滚
        eventPublisher.publishEvent(new EventRaised(event.getId(), goal.getSupervisedId(),
                goal.getSupervisorId(), goal.getSupervisorId(), EventType.COMPLETED, goalId,
                PushTemplate.DAILY));

        return new CompleteGoalView(completion.getId(), GoalView.from(next));
    }

    /**
     * 改当前目标的标题。
     *
     * <p>打完今天的卡后，当前目标就变成「明天那一条」。用户经常想顺手改一下措辞
     * （"背单词" → "背 50 个"），但**不该为此产生改期事件** ——
     * 日期没动，监督者也没有可执行的动作。所以这里只写 title 一列。
     *
     * <p>只有目标的归属人（被监督者）能改。
     */
    @Transactional(rollbackFor = Exception.class)
    public GoalView renameGoal(Long userId, Long goalId, String title) {
        if (title == null || title.isBlank()) {
            throw new BusinessException(ErrorCode.GOAL_TITLE_EMPTY);
        }
        Goal goal = goalAccess.requireOwnedActive(userId, goalId);
        String trimmed = title.trim();

        // 只写变化的字段 —— 不能把整行覆盖回去，status/completedAt 会被冲掉
        Goal patch = new Goal();
        patch.setId(goalId);
        patch.setTitle(trimmed);
        goalMapper.updateById(patch);

        goal.setTitle(trimmed);
        return GoalView.from(goal);
    }

    /**
     * 改期：把当前目标挪到**明天**。
     *
     * <p>日期由服务端算（今天 + 1），客户端不能选 —— 让用户选日期等于把
     * 「什么时候算违约」交给违约方决定；而且对已过期的目标，「原到期日 + 1」
     * 可能还是今天，语义混乱（ADR-0008）。
     *
     * <p>旧目标被终止，接上一条新目标。产生一次「改期」事件。
     * 推送与扣额度在 T-065 一并处理；当前这条事件仍然**只在站内**。
     *
     * <p>只有目标的归属人（被监督者）能改自己的期。
     *
     * @param requestedDueDate 已废弃：老客户端还在传。传了就明确拒绝，不能悄悄忽略 ——
     *                         否则用户会以为自己选的日期生效了
     */
    @Transactional(rollbackFor = Exception.class)
    public GoalView postpone(Long userId, Long goalId, LocalDate requestedDueDate, String title) {
        if (requestedDueDate != null) {
            throw new BusinessException(ErrorCode.POSTPONE_ONLY_NEXT_DAY);
        }
        Goal goal = goalAccess.requireOwnedActive(userId, goalId);

        LocalDate today = LocalDate.now(clock);
        // 只允许「到期日 ≤ 今天」的目标推迟：还没到期就改期，是在给自己提前放假
        if (goal.getDueDate().isAfter(today)) {
            throw new BusinessException(ErrorCode.POSTPONE_ONLY_NEXT_DAY);
        }

        // 旧目标终止
        Goal postponed = new Goal();
        postponed.setId(goalId);
        postponed.setStatus(GoalStatus.POSTPONED);
        goalMapper.updateById(postponed);

        // 接上新目标：标题不填就沿用旧的
        Goal next = new Goal();
        // 同一条链、同一代次 —— 断卡之后才换代次
        next.setRelationId(goal.getRelationId());
        next.setSupervisedId(goal.getSupervisedId());
        next.setSupervisorId(goal.getSupervisorId());
        next.setTitle(title == null || title.isBlank() ? goal.getTitle() : title);
        next.setDueDate(today.plusDays(1));
        next.setStatus(GoalStatus.ACTIVE);
        goalMapper.insert(next);

        // 改期是"同一件事往后挪"，整份清单带过去（勾选重置）
        goalItemService.copyAll(goalId, next.getId());

        // 21:00 已经发过「未完成」的话，这次改期就是回应：把那条**未确认**的自动结案，
        // 收件箱里只留改期一条待确认。
        // 代价是 21:00 那次推送的额度不补回 —— 保守模型（ADR-0008）。
        eventMapper.markMissedReadIfUnconfirmed(goalId, EventType.NOT_COMPLETED.getCode(),
                LocalDateTime.now(clock));

        // 改期事件：收件人是监督者。推迟是契约变更，必须让他知道
        Event event = new Event();
        event.setRelationId(goal.getRelationId());
        event.setSupervisedId(goal.getSupervisedId());
        event.setSupervisorId(goal.getSupervisorId());
        event.setReceiverId(goal.getSupervisorId());
        event.setType(EventType.POSTPONED);
        event.setGoalId(goalId);
        event.setPushed(false);
        eventMapper.insert(event);

        // 在事务里发布，提交后推送
        eventPublisher.publishEvent(new EventRaised(event.getId(), goal.getSupervisedId(),
                goal.getSupervisorId(), goal.getSupervisorId(), EventType.POSTPONED, goalId,
                PushTemplate.DAILY));

        return GoalView.from(next);
    }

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
     * 目标详情：标题、到期日、清单、以及"当前这个用户能做什么"。
     *
     * <p>按 goalId 取 —— 当前目标本来就是个 id，以后日历复用同一个页面不用重写。
     */
    public GoalDetailView detail(Long userId, Long goalId) {
        Goal goal = goalAccess.requireMember(userId, goalId);
        List<GoalItemView> items = goalItemService.list(goalId);
        boolean checkable = goal.getStatus() == GoalStatus.ACTIVE
                && (goal.getDueDate() == null || !goal.getDueDate().isAfter(LocalDate.now(clock)));
        // 再推一次就是连续第 2 次：前端要提前弹确认（当天会按缺卡结算）
        Relation relation = relationMapper.selectByPair(
                goal.getSupervisedId(), goal.getSupervisorId(), RelationStatus.ACTIVE);
        Integer postpones = relation == null ? 0 : relation.getConsecutivePostpones();
        return GoalDetailView.of(goal, userId, items, checkable, postpones);
    }

    /**
     * 补建一个目标 —— 只在这条链**没有**进行中的目标时可用（链断过之后回来接着定）。
     *
     * <p>只有目标的归属人（被监督者）能定自己的目标。
     */
    @Transactional(rollbackFor = Exception.class)
    public GoalView createGoal(Long userId, Long supervisedId, Long supervisorId, String title) {
        Relation relation = relationMapper.selectLatestByPair(supervisedId, supervisorId);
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
        goal.setRelationId(relation.getId());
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
