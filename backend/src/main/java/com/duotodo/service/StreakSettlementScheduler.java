package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.AppProperties;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Relation;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 每天 00:05 结算「昨天」—— 契约的账在这里结。
 *
 * <p>判定只看昨天到期的那条目标，加上监督者在 23:59 前确认没有（ADR-0009）：
 * <ul>
 *   <li>完成 + 已确认 → 履约，连胜 +1</li>
 *   <li>推迟 + 已确认，且不是连续第 2 次 → 履约，连续推迟 +1</li>
 *   <li>推迟 + 已确认，但已经是第 2 次 → 缺卡</li>
 *   <li>完成了/推迟了但监督者没确认 → 缺卡（监督者那一侧）</li>
 *   <li>没完成也没推迟 → 缺卡（被监督者那一侧）</li>
 * </ul>
 *
 * <p>**豁免**：缺卡时如果手里有一张没过期的，自动消耗、连胜照常 +1，并发一条站内消息。
 * 每连续 7 天履约（含被豁免覆盖的天）获得/刷新一张，有效期 7 天，不叠加。
 *
 * <p>**幂等**靠一条带条件的 UPDATE（{@code last_settled_on < 今天要结的那天}），
 * 不是「先查再写」：多实例同时跑时只有一条能改到。豁免的消耗也走这一句 ——
 * 条件不成立就改不到，所以不会消耗两次。
 *
 * <p>**一条关系失败不影响整批**：每条的异常就地吞掉并记 error，下一批继续。
 *
 * <p>断卡状态流转在 {@code T-069}；当前版本缺卡且无豁免只把连胜归零。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StreakSettlementScheduler {

    private final RelationMapper relationMapper;
    private final GoalMapper goalMapper;
    private final EventMapper eventMapper;
    private final AppProperties appProperties;
    private final Clock clock;

    /**
     * 结算昨天。cron 默认 00:05 —— 23:59 截止，留 5 分钟给「最后一分钟才确认」的请求落库。
     */
    @Scheduled(cron = "${app.schedule.streak-settlement-cron}")
    public void settleYesterday() {
        LocalDate yesterday = LocalDate.now(clock).minusDays(1);
        List<Relation> relations = relationMapper.selectAllActive();
        if (relations.isEmpty()) {
            log.debug("没有进行中的关系，跳过结算");
            return;
        }

        int settled = 0;
        for (Relation relation : relations) {
            try {
                if (settleOne(relation, yesterday)) {
                    settled++;
                }
            } catch (RuntimeException ex) {
                // 一条出问题不能拖垮整批
                log.error("结算失败 relationId={} settledOn={}", relation.getId(), yesterday, ex);
            }
        }
        log.info("连胜结算完成 settledOn={} 已结 {} 条关系", yesterday, settled);
    }

    /**
     * 结算一条关系。
     *
     * @return 真的改到了才返回 true（已经结过就 false）
     */
    private boolean settleOne(Relation relation, LocalDate day) {
        if (relation.getLastSettledOn() != null && !relation.getLastSettledOn().isBefore(day)) {
            // 已经结过这一天了（任务重复执行 / 多实例）
            return false;
        }

        Goal goal = goalOf(relation, day);
        Verdict verdict = judge(goal, relation);
        LocalDateTime now = LocalDateTime.now(clock);

        boolean immuneUsed = verdict == Verdict.MISSED && hasUsableImmunity(relation, now);
        int streak = verdict == Verdict.PERFORMED || immuneUsed
                ? relation.getStreakCount() + 1
                : (verdict == Verdict.NOTHING ? relation.getStreakCount() : 0);
        int postpones = verdict == Verdict.PERFORMED && isPostponed(goal)
                ? relation.getConsecutivePostpones() + 1
                : 0;

        // 连续第 7 天履约（含被豁免覆盖的天）→ 获得或刷新一张，不叠加
        boolean counted = verdict == Verdict.PERFORMED || immuneUsed;
        LocalDateTime immunity = immunityAfterSettlement(relation, immuneUsed, now);
        if (counted && streak % 7 == 0) {
            immunity = now.plusDays(appProperties.getContract().getImmunityDays());
        }

        int updated = relationMapper.recordSettlement(
                relation.getId(), streak, postpones, day, immunity);
        if (updated == 0) {
            // 并发下别人先结了
            return false;
        }
        log.info("结算 relationId={} settledOn={} verdict={} immuneUsed={} streak={} postpones={}",
                relation.getId(), day, verdict, immuneUsed, streak, postpones);

        if (immuneUsed) {
            // 站内消息，不推微信、不扣额度
            writeImmunityUsed(relation, goal);
        }
        return true;
    }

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
     * 结算后这张豁免还在不在。
     *
     * <p>用掉了、或者已经过期了 → 置空（过期的不留着，免得下次误判）；
     * 否则原样保留。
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
     * 手里这张豁免还能用吗 —— 有过、而且还没过期。
     */
    private boolean hasUsableImmunity(Relation relation, LocalDateTime now) {
        return relation.getImmunityExpiresAt() != null
                && relation.getImmunityExpiresAt().isAfter(now);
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

    /**
     * 豁免被用掉：给被监督者一条站内消息。
     *
     * <p>写失败只记 warn —— 结算已经落库了，不能因为一条通知把状态改回去。
     */
    private void writeImmunityUsed(Relation relation, Goal goal) {
        try {
            Event event = new Event();
            event.setRelationId(relation.getId());
            event.setSupervisedId(relation.getSupervisedId());
            event.setSupervisorId(relation.getSupervisorId());
            event.setReceiverId(relation.getSupervisedId());
            event.setType(EventType.IMMUNITY_USED);
            event.setGoalId(goal.getId());
            event.setPushed(false);
            eventMapper.insert(event);
        } catch (RuntimeException ex) {
            log.warn("豁免站内消息写入失败 relationId={}", relation.getId(), ex);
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
        /** 缺卡：有豁免就消耗，否则连胜归零（断卡在 T-069）。 */
        MISSED,
        /** 没什么可判的（这一天没有目标）。 */
        NOTHING
    }
}
