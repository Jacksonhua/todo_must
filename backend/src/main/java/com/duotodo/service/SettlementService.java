package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.AppProperties;
import com.duotodo.common.PushTemplate;
import com.duotodo.domain.EventRaised;
import com.duotodo.entity.BreakReason;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 一条关系的每日结算 —— 契约的账在这里结。
 *
 * <p>判定只看这一天到期的目标，加上监督者在 23:59 前确认没有（ADR-0009）：
 * <ul>
 *   <li>完成 + 已确认 → 履约，连胜 +1</li>
 *   <li>推迟 + 已确认，且不是连续第 2 次 → 履约，连续推迟 +1</li>
 *   <li>推迟 + 已确认，但已经是第 2 次 → 缺卡</li>
 *   <li>完成了/推迟了但监督者没确认 → 缺卡（监督者那一侧）</li>
 *   <li>没完成也没推迟 → 缺卡（被监督者那一侧）</li>
 * </ul>
 *
 * <p>缺卡时：有豁免就消耗、连胜照常 +1；没有就**断卡** ——
 * 关系 `BROKEN`、该代次进行中的目标终止、双方各一条站内消息，微信按各自的 `break` 额度尝试。
 *
 * <p>**整个方法一个事务**：断卡、终止目标、两条消息、结算记录要么全成要么全不成。
 * 调用方（定时任务）逐条调用并各自兜异常，所以一条关系失败不影响整批。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettlementService {

    private static final int MILESTONE_DAYS = 7;

    private final RelationMapper relationMapper;
    private final GoalMapper goalMapper;
    private final EventMapper eventMapper;
    private final AppProperties appProperties;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * 结算一条关系的一天。
     *
     * @return 真的改到了才返回 true（已经结过就 false）
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean settle(Relation relation, LocalDate day) {
        if (relation.getLastSettledOn() != null && !relation.getLastSettledOn().isBefore(day)) {
            // 已经结过这一天了（任务重复执行 / 多实例）
            return false;
        }

        Goal goal = goalOf(relation, day);
        Verdict verdict = judge(goal, relation);
        LocalDateTime now = LocalDateTime.now(clock);

        boolean immuneUsed = verdict == Verdict.MISSED && hasUsableImmunity(relation, now);
        boolean counted = verdict == Verdict.PERFORMED || immuneUsed;
        int streak = counted ? relation.getStreakCount() + 1
                : (verdict == Verdict.NOTHING ? relation.getStreakCount() : 0);
        int postpones = verdict == Verdict.PERFORMED && isPostponed(goal)
                ? relation.getConsecutivePostpones() + 1
                : 0;

        // 连续第 7 天履约（含被豁免覆盖的天）→ 获得或刷新一张，不叠加
        LocalDateTime immunity = immunityAfterSettlement(relation, immuneUsed, now);
        if (counted && streak % MILESTONE_DAYS == 0) {
            immunity = now.plusDays(appProperties.getContract().getImmunityDays());
        }

        int updated = relationMapper.recordSettlement(
                relation.getId(), streak, postpones, day, immunity);
        if (updated == 0) {
            // 并发下别人先结了
            return false;
        }

        boolean broken = verdict == Verdict.MISSED && !immuneUsed;
        if (broken) {
            breakRelation(relation, goal, reasonOf(goal, relation));
        }

        log.info("结算 relationId={} settledOn={} verdict={} immuneUsed={} broken={} streak={} postpones={}",
                relation.getId(), day, verdict, immuneUsed, broken, streak, postpones);

        if (immuneUsed) {
            // 站内消息，不推微信、不扣额度
            writeEvent(relation, goal, EventType.IMMUNITY_USED, relation.getSupervisedId(), null);
        }
        return true;
    }

    // ---------- 判定 ----------

    /**
     * 判定这一天。没有目标（链早就断了）不算履约也不算缺卡 —— 没有可判的东西。
     */
    private Verdict judge(Goal goal, Relation relation) {
        if (goal == null || goal.getStatus() == GoalStatus.TERMINATED) {
            return Verdict.NOTHING;
        }
        if (goal.getStatus() == GoalStatus.COMPLETED) {
            return confirmed(goal, relation, EventType.COMPLETED) ? Verdict.PERFORMED : Verdict.MISSED;
        }
        if (goal.getStatus() == GoalStatus.POSTPONED) {
            if (!confirmed(goal, relation, EventType.POSTPONED)) {
                return Verdict.MISSED;
            }
            // 连续第 2 次推迟：当天按缺卡结算（第 1 天已经算过履约）
            return relation.getConsecutivePostpones() >= 1 ? Verdict.MISSED : Verdict.PERFORMED;
        }
        // 到期了还是 ACTIVE：被监督者没完成也没推迟
        return Verdict.MISSED;
    }

    /**
     * 断卡原因 —— 让收件人知道是自己没做还是对方没确认。
     */
    private BreakReason reasonOf(Goal goal, Relation relation) {
        if (goal != null && goal.getStatus() == GoalStatus.POSTPONED) {
            return relation.getConsecutivePostpones() >= 1
                    ? BreakReason.SECOND_POSTPONE
                    : BreakReason.SUPERVISOR_NOT_CONFIRMED;
        }
        if (goal != null && goal.getStatus() == GoalStatus.COMPLETED) {
            return BreakReason.SUPERVISOR_NOT_CONFIRMED;
        }
        return BreakReason.SUPERVISED_MISSED;
    }

    /**
     * 手里这张豁免还能用吗 —— 有过、而且还没过期。
     */
    private boolean hasUsableImmunity(Relation relation, LocalDateTime now) {
        return relation.getImmunityExpiresAt() != null
                && relation.getImmunityExpiresAt().isAfter(now);
    }

    /**
     * 结算后这张豁免还在不在：用掉了、或者已经过期 → 置空（过期的不留着，免得下次误判）。
     */
    private LocalDateTime immunityAfterSettlement(Relation relation, boolean immuneUsed, LocalDateTime now) {
        if (immuneUsed) {
            return null;
        }
        LocalDateTime current = relation.getImmunityExpiresAt();
        if (current != null && !current.isAfter(now)) {
            return null;
        }
        return current;
    }

    /**
     * 监督者在 23:59 前确认了吗。确认 = 那条事件（发给监督者的）写上了 {@code confirmed_at}。
     */
    private boolean confirmed(Goal goal, Relation relation, EventType type) {
        LocalDateTime confirmedAt = eventMapper.selectConfirmedAt(
                goal.getId(), type.getCode(), relation.getSupervisorId());
        if (confirmedAt == null) {
            return false;
        }
        // 过了零点才确认的，算第二天的动作 —— 当天已经按缺卡结算
        return confirmedAt.isBefore(goal.getDueDate().plusDays(1).atStartOfDay());
    }

    private boolean isPostponed(Goal goal) {
        return goal != null && goal.getStatus() == GoalStatus.POSTPONED;
    }

    // ---------- 断卡 ----------

    /**
     * 断卡：关系终止、目标终止、双方各一条站内消息。
     *
     * <p>{@code breakRelation} 是条件更新（只从 ACTIVE 转），所以并发下只有一个人能断，
     * 消息也就不会发两遍。
     */
    private void breakRelation(Relation relation, Goal goal, BreakReason reason) {
        int broken = relationMapper.breakRelation(
                relation.getId(), RelationStatus.BROKEN, RelationStatus.ACTIVE);
        if (broken == 0) {
            // 别人先断了 —— 消息已经在那边发过
            log.info("断卡时关系已不是 ACTIVE relationId={}", relation.getId());
            return;
        }

        Goal terminated = new Goal();
        terminated.setStatus(GoalStatus.TERMINATED);
        goalMapper.update(terminated, Wrappers.<Goal>lambdaUpdate()
                .eq(Goal::getRelationId, relation.getId())
                .eq(Goal::getStatus, GoalStatus.ACTIVE));

        // 站内必发，双方各一条；微信推送由监听器按各自的 break 额度尝试
        writeEvent(relation, goal, EventType.BROKEN, relation.getSupervisedId(), reason.getText());
        writeEvent(relation, goal, EventType.BROKEN, relation.getSupervisorId(), reason.getText());
    }

    // ---------- 事件 ----------

    /**
     * 写一条站内消息；{@code push=true} 的才发布推送事件（断卡），豁免消耗只留站内。
     */
    private void writeEvent(Relation relation, Goal goal, EventType type, Long receiverId, String reason) {
        Event event = new Event();
        event.setRelationId(relation.getId());
        event.setSupervisedId(relation.getSupervisedId());
        event.setSupervisorId(relation.getSupervisorId());
        event.setReceiverId(receiverId);
        event.setType(type);
        event.setGoalId(goal == null ? null : goal.getId());
        event.setReason(reason);
        event.setPushed(false);
        eventMapper.insert(event);

        if (type == EventType.BROKEN) {
            // 断卡用独立模板：额度专属，不会被日常推送吃掉
            eventPublisher.publishEvent(new EventRaised(event.getId(), relation.getSupervisedId(),
                    relation.getSupervisorId(), receiverId, type, event.getGoalId(),
                    PushTemplate.BREAK));
        }
    }

    /**
     * 这一天到期的目标。一条链同一天最多一条（改期会把旧目标置为 POSTPONED、新目标顺延）。
     */
    private Goal goalOf(Relation relation, LocalDate day) {
        return goalMapper.selectList(Wrappers.<Goal>lambdaQuery()
                        .eq(Goal::getRelationId, relation.getId())
                        .eq(Goal::getDueDate, day))
                .stream()
                .findFirst()
                .orElse(null);
    }

    /** 一天的判定结果。 */
    private enum Verdict {
        /** 履约：连胜 +1。 */
        PERFORMED,
        /** 缺卡：有豁免就消耗，否则断卡。 */
        MISSED,
        /** 没什么可判的（这一天没有目标）。 */
        NOTHING
    }
}
