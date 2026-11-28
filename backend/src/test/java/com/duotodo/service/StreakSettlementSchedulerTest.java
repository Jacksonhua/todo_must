package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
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
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StreakSettlementSchedulerTest {

    private static final Long RELATION_ID = 1L;
    private static final Long SUPERVISED_ID = 7L;
    private static final Long SUPERVISOR_ID = 9L;
    private static final Long GOAL_ID = 100L;
    /** 结算跑在 2026-11-15 00:05，结的是 11-14。 */
    private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 14);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 15, 0, 5);

    @Mock
    private RelationMapper relationMapper;

    @Mock
    private GoalMapper goalMapper;

    @Mock
    private EventMapper eventMapper;

    private StreakSettlementScheduler scheduler;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        AppProperties appProperties = new AppProperties();
        appProperties.getContract().setImmunityDays(7);
        scheduler = new StreakSettlementScheduler(
                relationMapper, goalMapper, eventMapper, appProperties, clock);

        when(relationMapper.selectAllActive()).thenReturn(List.of(relation(3, 0, null)));
        when(relationMapper.recordSettlement(anyLong(), anyInt(), anyInt(), any(), any())).thenReturn(1);
    }

    // ---------- 判定 ----------

    @Test
    @DisplayName("完成 + 23:59 前确认 → 连胜 +1")
    void completedAndConfirmed() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.atTime(22, 0));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 4, 0, YESTERDAY, null);
    }

    @Test
    @DisplayName("完成了但监督者没确认 → 缺卡，连胜归零")
    void completedButNotConfirmed() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 0, 0, YESTERDAY, null);
    }

    @Test
    @DisplayName("过了零点才确认 → 不算当天履约")
    void confirmedAfterMidnightCountsForNextDay() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.plusDays(1).atTime(0, 3));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 0, 0, YESTERDAY, null);
    }

    @Test
    @DisplayName("到期还是 ACTIVE → 被监督者缺卡")
    void stillActiveMeansMissed() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 0, 0, YESTERDAY, null);
    }

    @Test
    @DisplayName("第 1 次推迟 + 确认 → 履约，连续推迟 +1")
    void firstPostponePerforms() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.POSTPONED)));
        confirm(EventType.POSTPONED, YESTERDAY.atTime(12, 0));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 4, 1, YESTERDAY, null);
    }

    @Test
    @DisplayName("连续第 2 次推迟 → 当天按缺卡结算")
    void secondPostponeIsMissed() {
        when(relationMapper.selectAllActive()).thenReturn(List.of(relation(4, 1, null)));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.POSTPONED)));
        confirm(EventType.POSTPONED, YESTERDAY.atTime(12, 0));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 0, 0, YESTERDAY, null);
    }

    @Test
    @DisplayName("这一天没有目标：不判，只记结算日")
    void noGoalStillRecordsSettlement() {
        when(goalMapper.selectList(any())).thenReturn(List.of());

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 3, 0, YESTERDAY, null);
    }

    // ---------- 豁免 ----------

    @Test
    @DisplayName("缺卡但有豁免：消耗掉，连胜照常 +1，并发一条站内消息")
    void missedButImmuneKeepsStreak() {
        when(relationMapper.selectAllActive())
                .thenReturn(List.of(relation(3, 0, NOW.plusDays(2))));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 4, 0, YESTERDAY, null);

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).insert(captor.capture());
        assertThat(captor.getValue().getType()).isEqualTo(EventType.IMMUNITY_USED);
        assertThat(captor.getValue().getReceiverId()).isEqualTo(SUPERVISED_ID);
        assertThat(captor.getValue().getGoalId()).isEqualTo(GOAL_ID);
    }

    @Test
    @DisplayName("豁免已过期：不算覆盖，连胜归零，也不发消息")
    void expiredImmunityDoesNotCover() {
        when(relationMapper.selectAllActive())
                .thenReturn(List.of(relation(3, 0, NOW.minusMinutes(1))));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 0, 0, YESTERDAY, null);
        verify(eventMapper, never()).insert(any(Event.class));
    }

    @Test
    @DisplayName("连胜到第 7 天：获得一张豁免，7 天后过期")
    void seventhDayGrantsImmunity() {
        when(relationMapper.selectAllActive()).thenReturn(List.of(relation(6, 0, null)));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.atTime(20, 0));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 7, 0, YESTERDAY, NOW.plusDays(7));
    }

    @Test
    @DisplayName("第 14 天：已有豁免就把有效期刷新为 7 天，不叠加")
    void milestoneRefreshesExistingImmunity() {
        when(relationMapper.selectAllActive())
                .thenReturn(List.of(relation(13, 0, NOW.plusDays(1))));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.atTime(20, 0));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 14, 0, YESTERDAY, NOW.plusDays(7));
    }

    @Test
    @DisplayName("不是里程碑：豁免原样不动")
    void nonMilestoneKeepsImmunity() {
        LocalDateTime existing = NOW.plusDays(3);
        when(relationMapper.selectAllActive()).thenReturn(List.of(relation(3, 0, existing)));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.atTime(20, 0));

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(RELATION_ID, 4, 0, YESTERDAY, existing);
    }

    // ---------- 幂等 / 批处理 ----------

    @Test
    @DisplayName("已经结过这一天 → 直接跳过（幂等）")
    void alreadySettledIsSkipped() {
        Relation settled = relation(5, 0, null);
        settled.setLastSettledOn(YESTERDAY);
        when(relationMapper.selectAllActive()).thenReturn(List.of(settled));

        scheduler.settleYesterday();

        verify(relationMapper, never()).recordSettlement(anyLong(), anyInt(), anyInt(), any(), any());
    }

    @Test
    @DisplayName("条件更新没改到行（并发下别人先结了）→ 不写消息、不算本次结算")
    void concurrentSettlementIsNotCounted() {
        when(relationMapper.selectAllActive())
                .thenReturn(List.of(relation(3, 0, NOW.plusDays(2))));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));
        when(relationMapper.recordSettlement(anyLong(), anyInt(), anyInt(), any(), any())).thenReturn(0);

        scheduler.settleYesterday();

        verify(relationMapper).recordSettlement(
                eq(RELATION_ID), eq(4), eq(0), eq(YESTERDAY), isNull());
        // 没改到就不该发「用掉豁免」的消息，否则会重复通知
        verify(eventMapper, never()).insert(any(Event.class));
    }

    @Test
    @DisplayName("一条关系抛异常，不影响其他关系结算")
    void oneFailureDoesNotStopTheBatch() {
        Relation broken = relation(1, 0, null);
        broken.setId(2L);
        when(relationMapper.selectAllActive()).thenReturn(List.of(relation(3, 0, null), broken));
        when(goalMapper.selectList(any()))
                .thenThrow(new IllegalStateException("db down"))
                .thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        when(eventMapper.selectConfirmedAt(anyLong(), anyInt(), anyLong()))
                .thenReturn(YESTERDAY.atTime(20, 0));

        scheduler.settleYesterday();

        // 第一条炸了（goal 查询抛错），第二条仍然被结算：id=2、连胜 1 → 2
        verify(relationMapper).recordSettlement(eq(2L), eq(2), anyInt(), eq(YESTERDAY), any());
    }

    private void confirm(EventType type, LocalDateTime confirmedAt) {
        when(eventMapper.selectConfirmedAt(GOAL_ID, type.getCode(), SUPERVISOR_ID))
                .thenReturn(confirmedAt);
    }

    private Relation relation(int streak, int postpones, LocalDateTime immunity) {
        Relation relation = new Relation();
        relation.setId(RELATION_ID);
        relation.setSupervisedId(SUPERVISED_ID);
        relation.setSupervisorId(SUPERVISOR_ID);
        relation.setGeneration(1);
        relation.setStatus(RelationStatus.ACTIVE);
        relation.setStreakCount(streak);
        relation.setConsecutivePostpones(postpones);
        relation.setImmunityExpiresAt(immunity);
        return relation;
    }

    private Goal goal(GoalStatus status) {
        Goal goal = new Goal();
        goal.setId(GOAL_ID);
        goal.setRelationId(RELATION_ID);
        goal.setSupervisedId(SUPERVISED_ID);
        goal.setSupervisorId(SUPERVISOR_ID);
        goal.setTitle("背单词");
        goal.setDueDate(YESTERDAY);
        goal.setStatus(status);
        return goal;
    }
}
