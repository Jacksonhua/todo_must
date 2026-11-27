package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.dto.FeedbackView;
import com.duotodo.entity.Comment;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.CommentMapper;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.SysUserMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FeedbackServiceTest {

    private static final Long SUPERVISED_ID = 7L;
    private static final Long SUPERVISOR_ID = 9L;
    private static final Long EVENT_ID = 300L;
    private static final Long GOAL_ID = 100L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 14, 10, 0);

    @Mock
    private EventMapper eventMapper;

    @Mock
    private GoalMapper goalMapper;

    @Mock
    private CompletionMapper completionMapper;

    @Mock
    private CommentMapper commentMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    private FeedbackService service;

    @BeforeEach
    void setUp() {
        EventLookups lookups = new EventLookups(goalMapper, completionMapper, commentMapper, sysUserMapper);
        service = new FeedbackService(eventMapper, lookups);
    }

    @Test
    @DisplayName("对方回应：返回监督者昵称、确认时间与评论")
    void feedbackIncludesSupervisorComments() {
        Event event = event();
        event.setConfirmedAt(NOW);
        when(eventMapper.selectFeedback(SUPERVISED_ID, 50)).thenReturn(List.of(event));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal()));
        when(commentMapper.selectList(any())).thenReturn(List.of(comment()));
        when(sysUserMapper.selectList(any())).thenReturn(List.of(supervisor()));

        List<FeedbackView> list = service.feedback(SUPERVISED_ID, 50);

        assertThat(list).hasSize(1);
        FeedbackView view = list.get(0);
        assertThat(view.goalTitle()).isEqualTo("背单词");
        assertThat(view.confirmedAt()).isEqualTo(NOW);
        // 被监督者还没看过 → 未读
        assertThat(view.supervisedReadAt()).isNull();
        // 这里要的是**监督者**的昵称，不是自己的
        assertThat(view.supervisorNickname()).isEqualTo("小明");
        assertThat(view.comments()).hasSize(1);
        assertThat(view.comments().get(0).content()).isEqualTo("厉害");
    }

    @Test
    @DisplayName("对方回应：没有回应时直接返回空，不查评论和用户")
    void feedbackSkipsQueriesWhenEmpty() {
        when(eventMapper.selectFeedback(SUPERVISED_ID, 50)).thenReturn(List.of());

        assertThat(service.feedback(SUPERVISED_ID, 50)).isEmpty();
        verify(commentMapper, never()).selectList(any());
        verify(sysUserMapper, never()).selectList(any());
    }

    @Test
    @DisplayName("角标：对方回应未读数")
    void unreadCount() {
        when(eventMapper.countFeedbackUnread(SUPERVISED_ID)).thenReturn(2);

        assertThat(service.unreadCount(SUPERVISED_ID)).isEqualTo(2);
    }

    private Event event() {
        Event event = new Event();
        event.setId(EVENT_ID);
        event.setSupervisedId(SUPERVISED_ID);
        event.setSupervisorId(SUPERVISOR_ID);
        event.setType(EventType.COMPLETED);
        event.setGoalId(GOAL_ID);
        event.setCreatedAt(NOW);
        return event;
    }

    private Goal goal() {
        Goal goal = new Goal();
        goal.setId(GOAL_ID);
        goal.setTitle("背单词");
        return goal;
    }

    private Comment comment() {
        Comment comment = new Comment();
        comment.setId(900L);
        comment.setEventId(EVENT_ID);
        comment.setSupervisorId(SUPERVISOR_ID);
        comment.setContent("厉害");
        comment.setCreatedAt(NOW);
        return comment;
    }

    private SysUser supervisor() {
        SysUser user = new SysUser();
        user.setId(SUPERVISOR_ID);
        user.setNickname("小明");
        user.setAvatarUrl("");
        return user;
    }
}
