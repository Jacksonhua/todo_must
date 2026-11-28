package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import com.duotodo.common.PushTemplate;
import com.duotodo.domain.EventRaised;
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
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SettlementServiceTest {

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

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private SettlementService settlementService;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        AppProperties appProperties = new AppProperties();
        appProperties.getContract().setImmunityDays(7);
        settlementService = new SettlementService(
                relationMapper, goalMapper, eventMapper, appProperties, eventPublisher, clock);

        when(relationMapper.recordSettlement(anyLong(), anyInt(), anyInt(), any(), any())).thenReturn(1);
        when(relationMapper.breakRelation(anyLong(), any(), any())).thenReturn(1);
    }

    // ---------- 判定 ----------

    @Test
    @DisplayName("完成 + 23:59 前确认 → 连胜 +1，不断卡")
    void completedAndConfirmed() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.atTime(22, 0));

        assertThat(settlementService.settle(relation(3, 0, null), YESTERDAY)).isTrue();

        verify(relationMapper).recordSettlement(RELATION_ID, 4, 0, YESTERDAY, null);
        verify(relationMapper, never()).breakRelation(anyLong(), any(), any());
    }

    @Test
    @DisplayName("完成了但监督者没确认 → 缺卡 → 断卡")
    void completedButNotConfirmedBreaks() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));

        settlementService.settle(relation(3, 0, null), YESTERDAY);

        verify(relationMapper).breakRelation(RELATION_ID, RelationStatus.BROKEN, RelationStatus.ACTIVE);
    }

    @Test
    @DisplayName("过了零点才确认 → 不算当天履约，断卡")
    void confirmedAfterMidnightCountsForNextDay() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.plusDays(1).atTime(0, 3));

        settlementService.settle(relation(3, 0, null), YESTERDAY);

        verify(relationMapper).breakRelation(RELATION_ID, RelationStatus.BROKEN, RelationStatus.ACTIVE);
    }

    @Test
    @DisplayName("第 1 次推迟 + 确认 → 履约，连续推迟 +1")
    void firstPostponePerforms() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.POSTPONED)));
        confirm(EventType.POSTPONED, YESTERDAY.atTime(12, 0));

        settlementService.settle(relation(3, 0, null), YESTERDAY);

        verify(relationMapper).recordSettlement(RELATION_ID, 4, 1, YESTERDAY, null);
        verify(relationMapper, never()).breakRelation(anyLong(), any(), any());
    }

    @Test
    @DisplayName("连续第 2 次推迟 → 缺卡 → 断卡，原因是「连续第 2 天推迟」")
    void secondPostponeBreaks() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.POSTPONED)));
        confirm(EventType.POSTPONED, YESTERDAY.atTime(12, 0));

        settlementService.settle(relation(4, 1, null), YESTERDAY);

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues().get(0).getReason()).isEqualTo("连续第 2 天推迟");
    }

    @Test
    @DisplayName("这一天没有目标：不判，只记结算日")
    void noGoalStillRecordsSettlement() {
        when(goalMapper.selectList(any())).thenReturn(List.of());

        settlementService.settle(relation(3, 0, null), YESTERDAY);

        verify(relationMapper).recordSettlement(RELATION_ID, 3, 0, YESTERDAY, null);
        verify(relationMapper, never()).breakRelation(anyLong(), any(), any());
    }

    // ---------- 豁免 ----------

    @Test
    @DisplayName("缺卡但有豁免：消耗掉，连胜照常 +1，不断卡")
    void missedButImmuneKeepsStreak() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));

        settlementService.settle(relation(3, 0, NOW.plusDays(2)), YESTERDAY);

        verify(relationMapper).recordSettlement(RELATION_ID, 4, 0, YESTERDAY, null);
        verify(relationMapper, never()).breakRelation(anyLong(), any(), any());

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).insert(captor.capture());
        assertThat(captor.getValue().getType()).isEqualTo(EventType.IMMUNITY_USED);
        assertThat(captor.getValue().getReceiverId()).isEqualTo(SUPERVISED_ID);
        // 豁免消息不推送
        verify(eventPublisher, never()).publishEvent(any(EventRaised.class));
    }

    @Test
    @DisplayName("豁免已过期：不覆盖，直接断卡，且把过期时间清掉")
    void expiredImmunityBreaks() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));

        settlementService.settle(relation(3, 0, NOW.minusMinutes(1)), YESTERDAY);

        verify(relationMapper).recordSettlement(RELATION_ID, 0, 0, YESTERDAY, null);
        verify(relationMapper).breakRelation(RELATION_ID, RelationStatus.BROKEN, RelationStatus.ACTIVE);
    }

    @Test
    @DisplayName("连胜到第 7 天：获得一张豁免，7 天后过期")
    void seventhDayGrantsImmunity() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.atTime(20, 0));

        settlementService.settle(relation(6, 0, null), YESTERDAY);

        verify(relationMapper).recordSettlement(RELATION_ID, 7, 0, YESTERDAY, NOW.plusDays(7));
    }

    @Test
    @DisplayName("第 14 天：已有豁免就刷新为 7 天，不叠加")
    void milestoneRefreshesExistingImmunity() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));
        confirm(EventType.COMPLETED, YESTERDAY.atTime(20, 0));

        settlementService.settle(relation(13, 0, NOW.plusDays(1)), YESTERDAY);

        verify(relationMapper).recordSettlement(RELATION_ID, 14, 0, YESTERDAY, NOW.plusDays(7));
    }

    // ---------- 断卡 ----------

    @Test
    @DisplayName("断卡：目标终止，双方各一条站内消息，都用 break 模板推")
    void breakTerminatesGoalsAndNotifiesBothSides() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));

        settlementService.settle(relation(3, 0, null), YESTERDAY);

        // 目标终止
        verify(goalMapper).update(any(Goal.class), any());

        ArgumentCaptor<Event> events = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper, times(2)).insert(events.capture());
        assertThat(events.getAllValues()).extracting(Event::getReceiverId)
                .containsExactly(SUPERVISED_ID, SUPERVISOR_ID);
        assertThat(events.getAllValues()).allSatisfy(event -> {
            assertThat(event.getType()).isEqualTo(EventType.BROKEN);
            assertThat(event.getReason()).isEqualTo("被监督者当天没完成");
        });

        ArgumentCaptor<EventRaised> raised = ArgumentCaptor.forClass(EventRaised.class);
        verify(eventPublisher, times(2)).publishEvent(raised.capture());
        assertThat(raised.getAllValues()).allSatisfy(event ->
                assertThat(event.template()).isEqualTo(PushTemplate.BREAK));
    }

    @Test
    @DisplayName("监督者没确认导致断卡：原因是「监督者没在当天确认」")
    void breakReasonPointsAtSupervisor() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.COMPLETED)));

        settlementService.settle(relation(3, 0, null), YESTERDAY);

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues().get(0).getReason()).isEqualTo("监督者没在当天确认");
    }

    @Test
    @DisplayName("并发下别人先断了：不发第二遍消息")
    void alreadyBrokenDoesNotNotifyTwice() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));
        when(relationMapper.breakRelation(anyLong(), any(), any())).thenReturn(0);

        settlementService.settle(relation(3, 0, null), YESTERDAY);

        verify(eventMapper, never()).insert(any(Event.class));
    }

    @Test
    @DisplayName("条件更新没改到行（并发下别人先结了）→ 什么都不做")
    void concurrentSettlementIsNotCounted() {
        when(goalMapper.selectList(any())).thenReturn(List.of(goal(GoalStatus.ACTIVE)));
        when(relationMapper.recordSettlement(anyLong(), anyInt(), anyInt(), any(), any())).thenReturn(0);

        assertThat(settlementService.settle(relation(3, 0, null), YESTERDAY)).isFalse();

        verify(relationMapper, never()).breakRelation(anyLong(), any(), any());
        verify(eventMapper, never()).insert(any(Event.class));
    }

    @Test
    @DisplayName("已经结过这一天 → 直接跳过（幂等）")
    void alreadySettledIsSkipped() {
        Relation settled = relation(5, 0, null);
        settled.setLastSettledOn(YESTERDAY);

        assertThat(settlementService.settle(settled, YESTERDAY)).isFalse();

        verify(relationMapper, never()).recordSettlement(anyLong(), anyInt(), anyInt(), any(), any());
    }

    // ---------- 造数据 ----------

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
