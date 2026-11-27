package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.PageResult;
import com.duotodo.dto.EventDetailView;
import com.duotodo.dto.EventSummaryView;
import com.duotodo.dto.InteractionResult;
import com.duotodo.entity.Comment;
import com.duotodo.entity.Completion;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.Relation;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.CommentMapper;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.SysUserMapper;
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
class EventServiceTest {

    private static final Long USER_ID = 9L;
    private static final Long SUPERVISED_ID = 7L;
    private static final Long EVENT_ID = 300L;
    private static final Long GOAL_ID = 100L;
    private static final Long COMPLETION_ID = 500L;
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

    @Mock
    private RelationMapper relationMapper;

    private EventService eventService;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        EventLookups lookups = new EventLookups(goalMapper, completionMapper, commentMapper, sysUserMapper);
        eventService = new EventService(eventMapper, goalMapper, completionMapper, commentMapper,
                relationMapper, sysUserMapper, lookups, fixed);
    }

    // ---------- 收件箱 ----------

    @Test
    @DisplayName("收件箱：返回事件摘要（对方昵称、目标、心得）")
    void inboxReturnsSummaries() {
        when(eventMapper.selectPage(any(Page.class), any())).thenReturn(pageOf(event()));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal()));
        when(completionMapper.selectList(any())).thenReturn(List.of(completion()));
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user()));

        PageResult<EventSummaryView> result = eventService.inbox(USER_ID, true, 1, 20);

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getList()).hasSize(1);
        EventSummaryView summary = result.getList().get(0);
        assertThat(summary.id()).isEqualTo(EVENT_ID);
        assertThat(summary.type()).isEqualTo(EventType.COMPLETED);
        assertThat(summary.goalTitle()).isEqualTo("背单词");
        assertThat(summary.note()).isEqualTo("今天背了 20 个");
        assertThat(summary.supervisedNickname()).isEqualTo("小红");
    }

    @Test
    @DisplayName("收件箱：没有事件时返回空列表")
    void inboxEmpty() {
        when(eventMapper.selectPage(any(Page.class), any())).thenReturn(pageOf());

        PageResult<EventSummaryView> result = eventService.inbox(USER_ID, true, 1, 20);

        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isZero();
    }

    @Test
    @DisplayName("收件箱：21 点后补打卡 —— 未完成事件带补上时间，完成事件标成补打卡")
    void lateCompletionIsMarked() {
        Event missed = event();
        missed.setType(EventType.NOT_COMPLETED);
        Event completed = event();
        completed.setId(301L);
        completed.setType(EventType.COMPLETED);

        when(eventMapper.selectPage(any(Page.class), any())).thenReturn(pageOf(missed, completed));
        Goal goal = goal();
        goal.setDueDate(LocalDate.of(2026, 11, 14));
        goal.setCompletedAt(LocalDateTime.of(2026, 11, 14, 22, 10));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal));
        when(completionMapper.selectList(any())).thenReturn(List.of(completion()));
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user()));

        List<EventSummaryView> list = eventService.inbox(USER_ID, true, 1, 20).getList();

        // 未完成那条：带上"后来补上了"的时刻，但它自己不是补打卡事件
        assertThat(list.get(0).goalCompletedAt()).isEqualTo(LocalDateTime.of(2026, 11, 14, 22, 10));
        assertThat(list.get(0).lateCompletion()).isFalse();
        // 完成那条：22:10 晚于到期日 21:00 → 补打卡
        assertThat(list.get(1).lateCompletion()).isTrue();
    }

    @Test
    @DisplayName("收件箱：21 点前完成不算补打卡")
    void earlyCompletionIsNotLate() {
        when(eventMapper.selectPage(any(Page.class), any())).thenReturn(pageOf(event()));
        Goal goal = goal();
        goal.setDueDate(LocalDate.of(2026, 11, 14));
        goal.setCompletedAt(LocalDateTime.of(2026, 11, 14, 20, 0));
        when(goalMapper.selectList(any())).thenReturn(List.of(goal));
        when(completionMapper.selectList(any())).thenReturn(List.of(completion()));
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user()));

        assertThat(eventService.inbox(USER_ID, true, 1, 20).getList().get(0).lateCompletion()).isFalse();
    }

    @Test
    @DisplayName("角标：待处理数按「未确认」算，类型码交给 SQL")
    void pendingCountPassesTypeCodes() {
        when(eventMapper.countPending(USER_ID, EventType.COMPLETED.getCode(),
                EventType.NOT_COMPLETED.getCode())).thenReturn(3);

        assertThat(eventService.pendingCount(USER_ID)).isEqualTo(3);
    }

    // ---------- 详情 ----------

    @Test
    @DisplayName("详情：返回目标、心得、对方资料与评论列表")
    void detailReturnsEverything() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal());
        when(completionMapper.selectById(COMPLETION_ID)).thenReturn(completion());
        when(sysUserMapper.selectById(SUPERVISED_ID)).thenReturn(user());
        when(commentMapper.selectList(any())).thenReturn(List.of(comment()));

        EventDetailView detail = eventService.detail(USER_ID, EVENT_ID);

        assertThat(detail.goalTitle()).isEqualTo("背单词");
        assertThat(detail.note()).isEqualTo("今天背了 20 个");
        assertThat(detail.supervisedNickname()).isEqualTo("小红");
        assertThat(detail.comments()).hasSize(1);
        assertThat(detail.comments().get(0).content()).isEqualTo("厉害");
    }

    @Test
    @DisplayName("详情：别人的事件 → 40301")
    void detailRejectsOtherSupervisor() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());

        assertThatThrownBy(() -> eventService.detail(99L, EVENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);
    }

    @Test
    @DisplayName("详情：事件不存在 → 40403")
    void detailMissingEvent() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(null);

        assertThatThrownBy(() -> eventService.detail(USER_ID, EVENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.EVENT_NOT_FOUND);
    }

    @Test
    @DisplayName("详情：被监督者也能看，但 canInteract=false")
    void detailVisibleToSupervisedReadOnly() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(commentMapper.selectList(any())).thenReturn(List.of());

        EventDetailView detail = eventService.detail(SUPERVISED_ID, EVENT_ID);

        assertThat(detail.id()).isEqualTo(EVENT_ID);
        assertThat(detail.canInteract()).isFalse();
    }

    @Test
    @DisplayName("详情：监督者 canInteract=true（能评论/确认）")
    void detailInteractableForSupervisor() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(commentMapper.selectList(any())).thenReturn(List.of());

        assertThat(eventService.detail(USER_ID, EVENT_ID).canInteract()).isTrue();
    }

    // ---------- 已读 ----------

    @Test
    @DisplayName("标记已读：写入 read_at")
    void markReadSetsTimestamp() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());

        eventService.markRead(USER_ID, EVENT_ID);

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).updateById(captor.capture());
        assertThat(captor.getValue().getReadAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("标记已读：已经读过就不再写")
    void markReadIsIdempotent() {
        Event read = event();
        read.setReadAt(NOW.minusHours(1));
        when(eventMapper.selectById(EVENT_ID)).thenReturn(read);

        eventService.markRead(USER_ID, EVENT_ID);

        verify(eventMapper, never()).updateById(any(Event.class));
    }

    @Test
    @DisplayName("标记已读：别人的事件 → 40301")
    void markReadRejectsOtherSupervisor() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());

        assertThatThrownBy(() -> eventService.markRead(99L, EVENT_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);
    }

    @Test
    @DisplayName("标记已读：被监督者写 supervised_read_at，不碰监督者的 read_at")
    void markReadSetsSupervisedTimestamp() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());

        eventService.markRead(SUPERVISED_ID, EVENT_ID);

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).updateById(captor.capture());
        assertThat(captor.getValue().getSupervisedReadAt()).isEqualTo(NOW);
        assertThat(captor.getValue().getReadAt()).isNull();
    }

    // ---------- 评论 + 确认 ----------

    @Test
    @DisplayName("评论并确认：写评论 + 首次确认 + 额度 +1")
    void interactCommentsAndConfirms() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(eventMapper.confirmIfNotConfirmed(EVENT_ID, NOW)).thenReturn(1);
        when(relationMapper.selectByPair(SUPERVISED_ID, USER_ID)).thenReturn(relation(2));

        InteractionResult result = eventService.interact(USER_ID, EVENT_ID, "厉害", true);

        assertThat(result.confirmed()).isTrue();
        assertThat(result.remainingCount()).isEqualTo(2);

        ArgumentCaptor<Comment> commentCaptor = ArgumentCaptor.forClass(Comment.class);
        verify(commentMapper).insert(commentCaptor.capture());
        assertThat(commentCaptor.getValue().getContent()).isEqualTo("厉害");
        assertThat(commentCaptor.getValue().getEventId()).isEqualTo(EVENT_ID);

        verify(relationMapper).incrementQuota(SUPERVISED_ID, USER_ID);
    }

    @Test
    @DisplayName("重复确认：额度不再 +1（幂等）")
    void interactIsIdempotent() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        // 已经确认过 → 条件更新一行都没改到
        when(eventMapper.confirmIfNotConfirmed(EVENT_ID, NOW)).thenReturn(0);
        when(relationMapper.selectByPair(SUPERVISED_ID, USER_ID)).thenReturn(relation(1));

        InteractionResult result = eventService.interact(USER_ID, EVENT_ID, "厉害", true);

        assertThat(result.confirmed()).isFalse();
        verify(relationMapper, never()).incrementQuota(any(), any());
    }

    @Test
    @DisplayName("拒绝微信授权：评论照写、待办也清掉，但不加额度")
    void interactWithoutGrant() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(eventMapper.confirmIfNotConfirmed(EVENT_ID, NOW)).thenReturn(1);
        when(relationMapper.selectByPair(SUPERVISED_ID, USER_ID)).thenReturn(relation(0));

        InteractionResult result = eventService.interact(USER_ID, EVENT_ID, "厉害", false);

        assertThat(result.confirmed()).isFalse();
        verify(commentMapper).insert(any(Comment.class));
        // 没授权也要把事件标成已处理，否则待办角标永远消不掉
        verify(eventMapper).confirmIfNotConfirmed(EVENT_ID, NOW);
        verify(relationMapper, never()).incrementQuota(any(), any());
    }

    @Test
    @DisplayName("只确认不评论：不写评论行")
    void interactWithoutContent() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(eventMapper.confirmIfNotConfirmed(EVENT_ID, NOW)).thenReturn(1);
        when(relationMapper.selectByPair(SUPERVISED_ID, USER_ID)).thenReturn(relation(1));

        eventService.interact(USER_ID, EVENT_ID, "   ", true);

        verify(commentMapper, never()).insert(any(Comment.class));
        verify(relationMapper).incrementQuota(SUPERVISED_ID, USER_ID);
    }

    @Test
    @DisplayName("评论别人的事件 → 40301")
    void interactRejectsOtherSupervisor() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());

        assertThatThrownBy(() -> eventService.interact(99L, EVENT_ID, "厉害", true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);
    }

    @Test
    @DisplayName("评论/确认：被监督者不能替监督者确认 → 40301")
    void interactRejectsSupervised() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());

        assertThatThrownBy(() -> eventService.interact(SUPERVISED_ID, EVENT_ID, "好", true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);
    }

    @Test
    @DisplayName("评论/确认：把被监督者的已读清掉 → 重新变成未读")
    void interactResetsSupervisedRead() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(relationMapper.selectByPair(SUPERVISED_ID, USER_ID)).thenReturn(relation(1));

        eventService.interact(USER_ID, EVENT_ID, "厉害", true);

        verify(eventMapper).resetSupervisedRead(EVENT_ID);
    }

    @Test
    @DisplayName("评论/确认：补上后的未完成事件可以评论，但不再确认")
    void interactDoesNotConfirmResolvedMissedEvent() {
        Event missed = event();
        missed.setType(EventType.NOT_COMPLETED);
        when(eventMapper.selectById(EVENT_ID)).thenReturn(missed);
        Goal completed = goal();
        completed.setCompletedAt(NOW);
        when(goalMapper.selectById(GOAL_ID)).thenReturn(completed);
        when(relationMapper.selectByPair(SUPERVISED_ID, USER_ID)).thenReturn(relation(1));

        InteractionResult result = eventService.interact(USER_ID, EVENT_ID, "下次早点", true);

        // 评论照写
        verify(commentMapper).insert(any(Comment.class));
        // 但不再确认：确认 = 授权一次订阅，过期的提醒不给补额度
        assertThat(result.confirmed()).isFalse();
        verify(eventMapper, never()).confirmIfNotConfirmed(any(), any());
        verify(relationMapper, never()).incrementQuota(any(), any());
    }

    @Test
    @DisplayName("评论/确认：没写内容也没确认成功 → 不重置已读")
    void interactDoesNotResetWhenNothingHappened() {
        when(eventMapper.selectById(EVENT_ID)).thenReturn(event());
        when(relationMapper.selectByPair(SUPERVISED_ID, USER_ID)).thenReturn(relation(1));

        eventService.interact(USER_ID, EVENT_ID, "  ", true);

        verify(eventMapper, never()).resetSupervisedRead(any());
    }

    private Relation relation(int remainingCount) {
        Relation relation = new Relation();
        relation.setSupervisedId(SUPERVISED_ID);
        relation.setSupervisorId(USER_ID);
        relation.setRemainingCount(remainingCount);
        return relation;
    }

    @SuppressWarnings("unchecked")
    private Page<Event> pageOf(Event... events) {
        Page<Event> page = new Page<>(1, 20);
        page.setRecords(List.of(events));
        page.setTotal(events.length);
        return page;
    }

    private Event event() {
        Event event = new Event();
        event.setId(EVENT_ID);
        event.setSupervisedId(SUPERVISED_ID);
        event.setSupervisorId(USER_ID);
        event.setType(EventType.COMPLETED);
        event.setGoalId(GOAL_ID);
        event.setCompletionId(COMPLETION_ID);
        event.setPushed(true);
        event.setCreatedAt(NOW);
        return event;
    }

    private Goal goal() {
        Goal goal = new Goal();
        goal.setId(GOAL_ID);
        goal.setTitle("背单词");
        return goal;
    }

    private Completion completion() {
        Completion completion = new Completion();
        completion.setId(COMPLETION_ID);
        completion.setGoalId(GOAL_ID);
        completion.setNote("今天背了 20 个");
        completion.setCompletedAt(NOW);
        return completion;
    }

    private Comment comment() {
        Comment comment = new Comment();
        comment.setId(900L);
        comment.setEventId(EVENT_ID);
        comment.setSupervisorId(USER_ID);
        comment.setContent("厉害");
        comment.setCreatedAt(NOW);
        return comment;
    }

    private SysUser user() {
        SysUser user = new SysUser();
        user.setId(SUPERVISED_ID);
        user.setNickname("小红");
        user.setAvatarUrl("");
        return user;
    }
}
