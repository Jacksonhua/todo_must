package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.BusinessException;
import com.duotodo.common.PushTemplate;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.CompleteGoalView;
import com.duotodo.dto.GoalDetailView;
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
import com.duotodo.mapper.GoalItemMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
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
class GoalServiceTest {

    private static final Long SUPERVISED_ID = 7L;
    private static final Long SUPERVISOR_ID = 9L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 14, 10, 0);

    @Mock
    private GoalMapper goalMapper;

    @Mock
    private RelationMapper relationMapper;

    @Mock
    private UserPushQuotaMapper userPushQuotaMapper;

    @Mock
    private CompletionMapper completionMapper;

    @Mock
    private EventMapper eventMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private GoalItemMapper goalItemMapper;

    private GoalItemService goalItemService;

    private GoalService goalService;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        GoalAccess goalAccess = new GoalAccess(goalMapper);
        goalItemService = new GoalItemService(goalItemMapper, goalAccess, fixed);
        GoalNoteService goalNoteService = new GoalNoteService(
                org.mockito.Mockito.mock(com.duotodo.mapper.GoalNoteMapper.class), goalAccess, fixed);
        goalService = new GoalService(goalMapper, relationMapper, userPushQuotaMapper, completionMapper,
                eventMapper, eventPublisher, goalAccess, goalItemService, goalNoteService, fixed);
        when(goalMapper.insert(any(Goal.class))).thenAnswer(invocation -> {
            invocation.<Goal>getArgument(0).setId(100L);
            return 1;
        });
    }

    // ---------- 查当前目标 ----------

    @Test
    @DisplayName("查当前目标：链上有进行中的目标就返回它")
    void currentGoalReturnsActiveGoal() {
        when(goalMapper.selectList(any())).thenReturn(List.of(activeGoal()));

        GoalView view = goalService.currentGoal(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID);

        assertThat(view).isNotNull();
        assertThat(view.title()).isEqualTo("背单词");
        assertThat(view.status()).isEqualTo(GoalStatus.ACTIVE);
    }

    @Test
    @DisplayName("查当前目标：链断过（没有进行中的目标）→ null")
    void currentGoalReturnsNullWhenChainBroken() {
        when(goalMapper.selectList(any())).thenReturn(List.of());

        assertThat(goalService.currentGoal(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID)).isNull();
    }

    @Test
    @DisplayName("查当前目标：非关系成员 → 40301")
    void currentGoalRejectsStranger() {
        assertThatThrownBy(() -> goalService.currentGoal(99L, SUPERVISED_ID, SUPERVISOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);
    }

    @Test
    @DisplayName("查当前目标：监督者也能看")
    void currentGoalVisibleToSupervisor() {
        when(goalMapper.selectList(any())).thenReturn(List.of(activeGoal()));

        assertThat(goalService.currentGoal(SUPERVISOR_ID, SUPERVISED_ID, SUPERVISOR_ID)).isNotNull();
    }

    // ---------- 补建目标 ----------

    @Test
    @DisplayName("补建目标：创建一条到期日=今天的进行中目标")
    void createGoalBuildsActiveGoal() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(activeRelation());
        when(goalMapper.selectList(any())).thenReturn(List.of());

        GoalView view = goalService.createGoal(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID, "跑步");

        assertThat(view.title()).isEqualTo("跑步");
        assertThat(view.dueDate()).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(view.status()).isEqualTo(GoalStatus.ACTIVE);

        ArgumentCaptor<Goal> captor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).insert(captor.capture());
        assertThat(captor.getValue().getSupervisedId()).isEqualTo(SUPERVISED_ID);
        assertThat(captor.getValue().getSupervisorId()).isEqualTo(SUPERVISOR_ID);
    }

    @Test
    @DisplayName("补建目标：链上已有进行中的目标 → 40904")
    void createGoalRejectedWhenActiveGoalExists() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(activeRelation());
        when(goalMapper.selectList(any())).thenReturn(List.of(activeGoal()));

        assertThatThrownBy(() -> goalService.createGoal(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID, "跑步"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ALREADY_EXISTS);
    }

    @Test
    @DisplayName("补建目标：只有目标归属人（被监督者）能定 → 40302")
    void createGoalRejectedForSupervisor() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(activeRelation());

        assertThatThrownBy(() -> goalService.createGoal(SUPERVISOR_ID, SUPERVISED_ID, SUPERVISOR_ID, "跑步"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_GOAL_OWNER);
    }

    @Test
    @DisplayName("补建目标：关系不存在 → 40401")
    void createGoalRejectedWhenRelationMissing() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(null);

        assertThatThrownBy(() -> goalService.createGoal(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID, "跑步"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RELATION_NOT_FOUND);
    }

    @Test
    @DisplayName("补建目标：关系已解散 → 40903")
    void createGoalRejectedWhenRelationDissolved() {
        Relation dissolved = relation();
        dissolved.setStatus(RelationStatus.DISSOLVED);
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(dissolved);

        assertThatThrownBy(() -> goalService.createGoal(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID, "跑步"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RELATION_DISSOLVED);
    }

    // ---------- 打卡 ----------

    @Test
    @DisplayName("打卡时拿到日常授权 → 被监督者自己的 daily +1")
    void completeGrantsDailyWhenAuthorised() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());
        when(completionMapper.insert(any(Completion.class))).thenAnswer(invocation -> {
            invocation.<Completion>getArgument(0).setId(500L);
            return 1;
        });

        goalService.complete(SUPERVISED_ID, 100L, null, "跑步", true);

        // 21:00 的提醒推给他自己，所以加在他自己的额度上
        verify(userPushQuotaMapper).increment(SUPERVISED_ID, PushTemplate.DAILY.getKey());
    }

    @Test
    @DisplayName("打卡没拿到授权 → 不加额度，打卡照样成功")
    void completeWithoutGrantDoesNotAddQuota() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());
        when(completionMapper.insert(any(Completion.class))).thenAnswer(invocation -> {
            invocation.<Completion>getArgument(0).setId(500L);
            return 1;
        });

        goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false);

        verify(userPushQuotaMapper, never()).increment(any(), any());
    }

    @Test
    @DisplayName("打卡：写打卡记录 + 目标完成 + 接上下一个目标 + 产生完成事件")
    void completeDoesEverythingInOneGo() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());
        when(completionMapper.insert(any(Completion.class))).thenAnswer(invocation -> {
            invocation.<Completion>getArgument(0).setId(500L);
            return 1;
        });

        CompleteGoalView view = goalService.complete(SUPERVISED_ID, 100L, "今天背了 20 个", "跑步 3 公里", false);

        assertThat(view.completionId()).isEqualTo(500L);
        assertThat(view.nextGoal().title()).isEqualTo("跑步 3 公里");
        assertThat(view.nextGoal().dueDate()).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(view.nextGoal().status()).isEqualTo(GoalStatus.ACTIVE);

        // 打卡记录
        ArgumentCaptor<Completion> completionCaptor = ArgumentCaptor.forClass(Completion.class);
        verify(completionMapper).insert(completionCaptor.capture());
        assertThat(completionCaptor.getValue().getGoalId()).isEqualTo(100L);
        assertThat(completionCaptor.getValue().getNote()).isEqualTo("今天背了 20 个");

        // 当前目标置为已完成
        ArgumentCaptor<Goal> completedCaptor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).updateById(completedCaptor.capture());
        assertThat(completedCaptor.getValue().getStatus()).isEqualTo(GoalStatus.COMPLETED);
        assertThat(completedCaptor.getValue().getCompletedAt()).isNotNull();

        // 接上的下一个目标
        ArgumentCaptor<Goal> nextCaptor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).insert(nextCaptor.capture());
        assertThat(nextCaptor.getValue().getSupervisedId()).isEqualTo(SUPERVISED_ID);
        assertThat(nextCaptor.getValue().getSupervisorId()).isEqualTo(SUPERVISOR_ID);
        assertThat(nextCaptor.getValue().getStatus()).isEqualTo(GoalStatus.ACTIVE);

        // 完成事件
        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).insert(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getType()).isEqualTo(EventType.COMPLETED);
        assertThat(eventCaptor.getValue().getGoalId()).isEqualTo(100L);
        assertThat(eventCaptor.getValue().getCompletionId()).isEqualTo(500L);
        assertThat(eventCaptor.getValue().getPushed()).isFalse();

        // 事件被抬起来 → 由监听器在事务提交后推送
        verify(eventPublisher).publishEvent(any(com.duotodo.domain.EventRaised.class));
    }

    @Test
    @DisplayName("补打卡：把未确认的未完成事件标成已读，不自动确认")
    void completeResolvesUnconfirmedMissedEvent() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false);

        verify(eventMapper).markMissedReadIfUnconfirmed(100L, EventType.NOT_COMPLETED.getCode(), NOW);
        // 确认 = 授权一次订阅，必须用户自己点，服务端不能代劳
        verify(eventMapper, never()).confirmIfNotConfirmed(any(), any(), any());
    }

    @Test
    @DisplayName("打卡：心得留空时存空字符串，不存 null")
    void completeWithoutNote() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false);

        ArgumentCaptor<Completion> captor = ArgumentCaptor.forClass(Completion.class);
        verify(completionMapper).insert(captor.capture());
        assertThat(captor.getValue().getNote()).isEmpty();
    }

    @Test
    @DisplayName("打卡：没填下一个目标 → 42201，链不可断")
    void completeRequiresNextGoal() {
        assertThatThrownBy(() -> goalService.complete(SUPERVISED_ID, 100L, "心得", "  ", false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NEXT_GOAL_REQUIRED);

        verify(completionMapper, org.mockito.Mockito.never()).insert(any(Completion.class));
    }

    @Test
    @DisplayName("打卡：目标不存在 → 40402")
    void completeMissingGoal() {
        when(goalMapper.selectById(100L)).thenReturn(null);

        assertThatThrownBy(() -> goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_NOT_FOUND);
    }

    @Test
    @DisplayName("打卡：不是自己的目标 → 40302")
    void completeRejectedForOtherOwner() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        assertThatThrownBy(() -> goalService.complete(SUPERVISOR_ID, 100L, null, "跑步", false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_GOAL_OWNER);
    }

    @Test
    @DisplayName("打卡：目标已完成 → 40901")
    void completeAlreadyCompletedGoal() {
        Goal completed = activeGoal();
        completed.setStatus(GoalStatus.COMPLETED);
        when(goalMapper.selectById(100L)).thenReturn(completed);

        assertThatThrownBy(() -> goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ALREADY_COMPLETED);
    }

    @Test
    @DisplayName("打卡：并发重复打卡被唯一键拦下 → 40901")
    void completeConcurrentDuplicate() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());
        when(completionMapper.insert(any(Completion.class)))
                .thenThrow(new org.springframework.dao.DuplicateKeyException("uk_goal"));

        assertThatThrownBy(() -> goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ALREADY_COMPLETED);
    }

    @Test
    @DisplayName("补打过期的目标：下一个目标定到今天")
    void completeOverdueGoalResetsDueDate() {
        Goal overdue = activeGoal();
        overdue.setDueDate(LocalDate.of(2026, 11, 1));
        when(goalMapper.selectById(100L)).thenReturn(overdue);

        CompleteGoalView view = goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false);

        assertThat(view.nextGoal().dueDate()).isEqualTo(LocalDate.of(2026, 11, 14));
    }

    @Test
    @DisplayName("打卡：明天的目标不能提前打 → 42211")
    void completeRejectedForFutureGoal() {
        Goal tomorrow = activeGoal();
        tomorrow.setDueDate(LocalDate.of(2026, 11, 15));
        when(goalMapper.selectById(100L)).thenReturn(tomorrow);

        assertThatThrownBy(() -> goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_NOT_DUE_YET);

        // 一条记录都不能写：不能因为"打完再说"把链条往前顶
        verify(completionMapper, never()).insert(any(Completion.class));
        verify(goalMapper, never()).insert(any(Goal.class));
    }

    @Test
    @DisplayName("打卡：今天到期的可以打（边界）")
    void completeAllowedOnDueDate() {
        Goal today = activeGoal();
        today.setDueDate(LocalDate.of(2026, 11, 14));
        when(goalMapper.selectById(100L)).thenReturn(today);

        CompleteGoalView view = goalService.complete(SUPERVISED_ID, 100L, null, "跑步", false);

        assertThat(view.nextGoal().dueDate()).isEqualTo(LocalDate.of(2026, 11, 15));
    }

    // ---------- 改目标标题 ----------

    @Test
    @DisplayName("改标题：只改标题，到期日和状态不动，也不产生事件")
    void renameChangesOnlyTitle() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        GoalView view = goalService.renameGoal(SUPERVISED_ID, 100L, "  背 50 个  ");

        // 去掉首尾空格
        assertThat(view.title()).isEqualTo("背 50 个");
        assertThat(view.dueDate()).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(view.status()).isEqualTo(GoalStatus.ACTIVE);

        ArgumentCaptor<Goal> captor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).updateById(captor.capture());
        // 只写 id + title，不碰 status/completedAt
        assertThat(captor.getValue().getId()).isEqualTo(100L);
        assertThat(captor.getValue().getTitle()).isEqualTo("背 50 个");
        assertThat(captor.getValue().getStatus()).isNull();

        verify(eventMapper, never()).insert(any(Event.class));
    }

    @Test
    @DisplayName("改标题：空标题 → 42202")
    void renameRejectsBlankTitle() {
        assertThatThrownBy(() -> goalService.renameGoal(SUPERVISED_ID, 100L, "   "))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_TITLE_EMPTY);
    }

    @Test
    @DisplayName("改标题：不是自己的目标 → 40302")
    void renameRejectedForOtherOwner() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        assertThatThrownBy(() -> goalService.renameGoal(SUPERVISOR_ID, 100L, "跑步"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_GOAL_OWNER);
    }

    @Test
    @DisplayName("改标题：已经打过卡的目标不能改 → 40901")
    void renameRejectedForCompletedGoal() {
        Goal done = activeGoal();
        done.setStatus(GoalStatus.COMPLETED);
        when(goalMapper.selectById(100L)).thenReturn(done);

        assertThatThrownBy(() -> goalService.renameGoal(SUPERVISED_ID, 100L, "跑步"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ALREADY_COMPLETED);
    }

    @Test
    @DisplayName("目标详情带上「连续推迟几次」—— 前端据此弹第 2 次确认")
    void detailCarriesConsecutivePostpones() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());
        when(goalItemService.list(100L)).thenReturn(List.of());
        Relation relation = new Relation();
        relation.setConsecutivePostpones(1);
        when(relationMapper.selectByPair(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE))
                .thenReturn(relation);

        GoalDetailView detail = goalService.detail(SUPERVISED_ID, 100L);

        assertThat(detail.consecutivePostpones()).isEqualTo(1);
    }

    // ---------- 改期 ----------

    @Test
    @DisplayName("改期：旧目标终止 + 接上新目标 + 产生改期事件")
    void postponeTerminatesOldAndCreatesNew() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        GoalView view = goalService.postpone(SUPERVISED_ID, 100L, null, null);

        // 标题不填就沿用旧的
        assertThat(view.title()).isEqualTo("背单词");
        // 今天 = 2026-11-14，改期只能到明天
        assertThat(view.dueDate()).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(view.status()).isEqualTo(GoalStatus.ACTIVE);

        ArgumentCaptor<Goal> terminatedCaptor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).updateById(terminatedCaptor.capture());
        assertThat(terminatedCaptor.getValue().getStatus()).isEqualTo(GoalStatus.POSTPONED);

        ArgumentCaptor<Goal> nextCaptor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).insert(nextCaptor.capture());
        assertThat(nextCaptor.getValue().getDueDate()).isEqualTo(LocalDate.of(2026, 11, 15));
        assertThat(nextCaptor.getValue().getStatus()).isEqualTo(GoalStatus.ACTIVE);

        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).insert(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getType()).isEqualTo(EventType.POSTPONED);
        assertThat(eventCaptor.getValue().getPushed()).isFalse();
    }

    @Test
    @DisplayName("改期：可以顺便改标题")
    void postponeCanAlsoChangeTitle() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        GoalView view = goalService.postpone(SUPERVISED_ID, 100L, null, "挂号");

        assertThat(view.title()).isEqualTo("挂号");
    }

    @Test
    @DisplayName("改期：目标还没到期 → 42212")
    void postponeRejectsNotYetDue() {
        Goal tomorrow = activeGoal();
        tomorrow.setDueDate(LocalDate.of(2026, 11, 15));
        when(goalMapper.selectById(100L)).thenReturn(tomorrow);

        assertThatThrownBy(() -> goalService.postpone(SUPERVISED_ID, 100L, null, null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.POSTPONE_ONLY_NEXT_DAY);
    }

    @Test
    @DisplayName("改期：客户端还在传日期 → 42212，不悄悄忽略")
    void postponeRejectsClientSuppliedDate() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        assertThatThrownBy(() -> goalService.postpone(
                SUPERVISED_ID, 100L, LocalDate.of(2026, 11, 20), null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.POSTPONE_ONLY_NEXT_DAY);
    }

    @Test
    @DisplayName("改期：不是自己的目标 → 40302")
    void postponeRejectedForOtherOwner() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        assertThatThrownBy(() -> goalService.postpone(SUPERVISOR_ID, 100L, null, null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_GOAL_OWNER);
    }

    @Test
    @DisplayName("改期：目标已完成 → 40901")
    void postponeRejectedForCompletedGoal() {
        Goal completed = activeGoal();
        completed.setStatus(GoalStatus.COMPLETED);
        when(goalMapper.selectById(100L)).thenReturn(completed);

        assertThatThrownBy(() -> goalService.postpone(SUPERVISED_ID, 100L, null, null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ALREADY_COMPLETED);
    }

    @Test
    @DisplayName("改期：目标不存在 → 40402")
    void postponeMissingGoal() {
        when(goalMapper.selectById(100L)).thenReturn(null);

        assertThatThrownBy(() -> goalService.postpone(SUPERVISED_ID, 100L, null, null))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_NOT_FOUND);
    }

    @Test
    @DisplayName("改期：推给监督者，并把他那条未确认的「未完成」结案")
    void postponePushesSupervisorAndClosesMissedEvent() {
        when(goalMapper.selectById(100L)).thenReturn(activeGoal());

        goalService.postpone(SUPERVISED_ID, 100L, null, null);

        // 21:00 那条「未完成」自动结案，收件箱只留改期一条
        verify(eventMapper).markMissedReadIfUnconfirmed(
                org.mockito.ArgumentMatchers.eq(100L),
                org.mockito.ArgumentMatchers.eq(EventType.NOT_COMPLETED.getCode()),
                any(LocalDateTime.class));

        ArgumentCaptor<com.duotodo.domain.EventRaised> raisedCaptor =
                ArgumentCaptor.forClass(com.duotodo.domain.EventRaised.class);
        verify(eventPublisher).publishEvent(raisedCaptor.capture());
        assertThat(raisedCaptor.getValue().receiverId()).isEqualTo(SUPERVISOR_ID);
        assertThat(raisedCaptor.getValue().type()).isEqualTo(EventType.POSTPONED);
    }

    private Goal activeGoal() {
        Goal goal = new Goal();
        goal.setId(100L);
        goal.setSupervisedId(SUPERVISED_ID);
        goal.setSupervisorId(SUPERVISOR_ID);
        goal.setTitle("背单词");
        goal.setDueDate(LocalDate.of(2026, 11, 14));
        goal.setStatus(GoalStatus.ACTIVE);
        return goal;
    }    private Relation activeRelation() {
        Relation relation = relation();
        relation.setStatus(RelationStatus.ACTIVE);
        return relation;
    }

    private Relation relation() {
        Relation relation = new Relation();
        relation.setSupervisedId(SUPERVISED_ID);
        relation.setSupervisorId(SUPERVISOR_ID);
        return relation;
    }
}
