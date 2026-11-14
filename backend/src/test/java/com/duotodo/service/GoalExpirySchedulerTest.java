package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.domain.EventRaised;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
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
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GoalExpirySchedulerTest {

    private static final Long SUPERVISED_ID = 7L;
    private static final Long SUPERVISOR_ID = 9L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 14, 21, 0);

    @Mock
    private GoalMapper goalMapper;

    @Mock
    private EventMapper eventMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    private GoalExpiryScheduler scheduler;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        scheduler = new GoalExpiryScheduler(goalMapper, eventMapper, eventPublisher, fixed);
    }

    @Test
    @DisplayName("到期未完成的目标：产生「未完成」事件并触发推送")
    void raisesMissedEvent() {
        when(goalMapper.selectList(any())).thenReturn(List.of(activeGoal(100L)));
        when(eventMapper.insert(any(Event.class))).thenAnswer(invocation -> {
            invocation.<Event>getArgument(0).setId(300L);
            return 1;
        });

        scheduler.markMissedGoals();

        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).insert(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getType()).isEqualTo(EventType.NOT_COMPLETED);
        assertThat(eventCaptor.getValue().getGoalId()).isEqualTo(100L);
        assertThat(eventCaptor.getValue().getSupervisedId()).isEqualTo(SUPERVISED_ID);
        assertThat(eventCaptor.getValue().getSupervisorId()).isEqualTo(SUPERVISOR_ID);
        assertThat(eventCaptor.getValue().getPushed()).isFalse();

        ArgumentCaptor<EventRaised> raisedCaptor = ArgumentCaptor.forClass(EventRaised.class);
        verify(eventPublisher).publishEvent(raisedCaptor.capture());
        assertThat(raisedCaptor.getValue().type()).isEqualTo(EventType.NOT_COMPLETED);
    }

    @Test
    @DisplayName("任务重复执行：唯一键冲突被吞掉，不重复发事件")
    void idempotentOnRepeatedRun() {
        when(goalMapper.selectList(any())).thenReturn(List.of(activeGoal(100L)));
        when(eventMapper.insert(any(Event.class))).thenThrow(new DuplicateKeyException("uk_goal_type"));

        scheduler.markMissedGoals();

        verify(eventPublisher, never()).publishEvent(any(EventRaised.class));
    }

    @Test
    @DisplayName("今天没有到期目标：什么都不做")
    void nothingDue() {
        when(goalMapper.selectList(any())).thenReturn(List.of());

        scheduler.markMissedGoals();

        verify(eventMapper, never()).insert(any(Event.class));
        verify(eventPublisher, never()).publishEvent(any(EventRaised.class));
    }

    @Test
    @DisplayName("一条出问题不拖垮整批")
    void oneFailureDoesNotStopTheBatch() {
        when(goalMapper.selectList(any())).thenReturn(List.of(activeGoal(100L), activeGoal(101L)));
        when(eventMapper.insert(any(Event.class)))
                .thenThrow(new IllegalStateException("boom"))
                .thenAnswer(invocation -> {
                    invocation.<Event>getArgument(0).setId(301L);
                    return 1;
                });

        scheduler.markMissedGoals();

        verify(eventMapper, times(2)).insert(any(Event.class));
        verify(eventPublisher, times(1)).publishEvent(any(EventRaised.class));
    }

    private Goal activeGoal(Long id) {
        Goal goal = new Goal();
        goal.setId(id);
        goal.setSupervisedId(SUPERVISED_ID);
        goal.setSupervisorId(SUPERVISOR_ID);
        goal.setTitle("背单词");
        goal.setDueDate(LocalDate.of(2026, 11, 14));
        goal.setStatus(GoalStatus.ACTIVE);
        return goal;
    }
}
