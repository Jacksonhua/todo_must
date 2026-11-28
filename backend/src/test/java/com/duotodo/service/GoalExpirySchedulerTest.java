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
        verify(eventMapper, times(2)).insert(eventCaptor.capture());
        List<Event> events = eventCaptor.getAllValues();
        // 监督者一行、被监督者自己一行
        assertThat(events).extracting(Event::getReceiverId)
                .containsExactly(SUPERVISOR_ID, SUPERVISED_ID);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.getType()).isEqualTo(EventType.NOT_COMPLETED);
            assertThat(event.getGoalId()).isEqualTo(100L);
            assertThat(event.getSupervisedId()).isEqualTo(SUPERVISED_ID);
            assertThat(event.getSupervisorId()).isEqualTo(SUPERVISOR_ID);
            assertThat(event.getPushed()).isFalse();
        });

        ArgumentCaptor<EventRaised> raisedCaptor = ArgumentCaptor.forClass(EventRaised.class);
        verify(eventPublisher, times(2)).publishEvent(raisedCaptor.capture());
        assertThat(raisedCaptor.getAllValues()).extracting(EventRaised::receiverId)
                .containsExactly(SUPERVISOR_ID, SUPERVISED_ID);
        assertThat(raisedCaptor.getAllValues()).allSatisfy(raised ->
                assertThat(raised.type()).isEqualTo(EventType.NOT_COMPLETED));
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
    @DisplayName("监督者那行已存在：被监督者那行照样写（按行兜唯一键）")
    void duplicateForOneReceiverDoesNotSkipTheOther() {
        when(goalMapper.selectList(any())).thenReturn(List.of(activeGoal(100L)));
        when(eventMapper.insert(any(Event.class)))
                // 第一行（监督者）撞唯一键
                .thenThrow(new DuplicateKeyException("uk_goal_type_receiver"))
                // 第二行（被监督者）正常写入
                .thenAnswer(invocation -> {
                    invocation.<Event>getArgument(0).setId(302L);
                    return 1;
                });

        scheduler.markMissedGoals();

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues().get(1).getReceiverId()).isEqualTo(SUPERVISED_ID);
        verify(eventPublisher, times(1)).publishEvent(any(EventRaised.class));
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

        // 2 个目标 x 2 个收件人 = 4 次尝试，其中 1 次抛异常不影响其余 3 次
        verify(eventMapper, times(4)).insert(any(Event.class));
        verify(eventPublisher, times(3)).publishEvent(any(EventRaised.class));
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
