package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.GoalItemRequest;
import com.duotodo.dto.GoalItemView;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalItem;
import com.duotodo.entity.GoalStatus;
import com.duotodo.mapper.GoalItemMapper;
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
class GoalItemServiceTest {

    private static final Long OWNER = 7L;
    private static final Long SUPERVISOR = 9L;
    private static final Long GOAL_ID = 100L;
    private static final Long ITEM_ID = 500L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 14, 10, 0);

    @Mock
    private GoalItemMapper goalItemMapper;

    @Mock
    private GoalAccess goalAccess;

    private GoalItemService service;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new GoalItemService(goalItemMapper, goalAccess, fixed);
    }

    // ---------- 勾选 ----------

    @Test
    @DisplayName("勾选：今天到期的目标可以勾")
    void setDoneOnDueGoal() {
        when(goalAccess.requireOwnedActive(OWNER, GOAL_ID)).thenReturn(goal(LocalDate.of(2026, 11, 14)));
        when(goalItemMapper.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, GOAL_ID, false));

        GoalItemView view = service.setDone(OWNER, GOAL_ID, ITEM_ID, true);

        assertThat(view.done()).isTrue();
        ArgumentCaptor<GoalItem> captor = ArgumentCaptor.forClass(GoalItem.class);
        verify(goalItemMapper).updateById(captor.capture());
        assertThat(captor.getValue().getDone()).isTrue();
    }

    @Test
    @DisplayName("勾选：明天那份不能提前勾 → 42211（和打卡同一条线）")
    void setDoneRejectedForFutureGoal() {
        when(goalAccess.requireOwnedActive(OWNER, GOAL_ID)).thenReturn(goal(LocalDate.of(2026, 11, 15)));

        assertThatThrownBy(() -> service.setDone(OWNER, GOAL_ID, ITEM_ID, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_NOT_DUE_YET);

        verify(goalItemMapper, never()).updateById(any(GoalItem.class));
    }

    @Test
    @DisplayName("勾选：拿别的目标的 itemId → 40406（防越权串目标）")
    void setDoneRejectsForeignKeyedItem() {
        when(goalAccess.requireOwnedActive(OWNER, GOAL_ID)).thenReturn(goal(LocalDate.of(2026, 11, 14)));
        when(goalItemMapper.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, 999L, false));

        assertThatThrownBy(() -> service.setDone(OWNER, GOAL_ID, ITEM_ID, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ITEM_NOT_FOUND);
    }

    @Test
    @DisplayName("勾选：监督者改不动（归属校验在 GoalAccess 里）")
    void setDoneRejectedForSupervisor() {
        when(goalAccess.requireOwnedActive(SUPERVISOR, GOAL_ID))
                .thenThrow(new BusinessException(ErrorCode.NOT_GOAL_OWNER));

        assertThatThrownBy(() -> service.setDone(SUPERVISOR, GOAL_ID, ITEM_ID, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_GOAL_OWNER);
    }

    @Test
    @DisplayName("勾选：勾上以后不能取消 → 40906，且不写库")
    void uncheckingDoneItemIsRejected() {
        when(goalAccess.requireOwnedActive(OWNER, GOAL_ID)).thenReturn(goal(LocalDate.of(2026, 11, 14)));
        when(goalItemMapper.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, GOAL_ID, true));

        assertThatThrownBy(() -> service.setDone(OWNER, GOAL_ID, ITEM_ID, false))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.GOAL_ITEM_ALREADY_DONE);

        verify(goalItemMapper, never()).updateById(any(GoalItem.class));
    }

    @Test
    @DisplayName("勾选：重复勾同一项是幂等的，不重复写库")
    void tickingDoneItemAgainIsIdempotent() {
        when(goalAccess.requireOwnedActive(OWNER, GOAL_ID)).thenReturn(goal(LocalDate.of(2026, 11, 14)));
        when(goalItemMapper.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, GOAL_ID, true));

        GoalItemView view = service.setDone(OWNER, GOAL_ID, ITEM_ID, true);

        assertThat(view.done()).isTrue();
        verify(goalItemMapper, never()).updateById(any(GoalItem.class));
    }

    @Test
    @DisplayName("勾选：本来没勾的项发「取消」是空操作，不写库")
    void uncheckingUntouchedItemChangesNothing() {
        when(goalAccess.requireOwnedActive(OWNER, GOAL_ID)).thenReturn(goal(LocalDate.of(2026, 11, 14)));
        when(goalItemMapper.selectById(ITEM_ID)).thenReturn(item(ITEM_ID, GOAL_ID, false));

        GoalItemView view = service.setDone(OWNER, GOAL_ID, ITEM_ID, false);

        assertThat(view.done()).isFalse();
        verify(goalItemMapper, never()).updateById(any(GoalItem.class));
    }

    // ---------- 编辑清单 ----------

    @Test
    @DisplayName("编辑：有 id 的只改文字和标记，**保留 done**；缺席的删除；新加的未勾")
    void replaceKeepsDoneAndDeletesRemoved() {
        when(goalAccess.requireOwnedActive(OWNER, GOAL_ID)).thenReturn(goal(LocalDate.of(2026, 11, 14)));
        when(goalItemMapper.selectList(any())).thenReturn(List.of(
                item(ITEM_ID, GOAL_ID, true),
                item(501L, GOAL_ID, false)));

        service.replace(OWNER, GOAL_ID, List.of(
                new GoalItemRequest(ITEM_ID, "  改个措辞  ", true, false, true),
                new GoalItemRequest(null, "新加一项", false, true, false)));

        // 1) 有 id 的那项：只写 title/标记/顺序，没有 done
        ArgumentCaptor<GoalItem> update = ArgumentCaptor.forClass(GoalItem.class);
        verify(goalItemMapper).updateById(update.capture());
        assertThat(update.getValue().getId()).isEqualTo(ITEM_ID);
        assertThat(update.getValue().getTitle()).isEqualTo("改个措辞");
        assertThat(update.getValue().getDone()).isNull();

        // 2) 新加的那项：done 必须是 false，不能从客户端传
        ArgumentCaptor<GoalItem> insert = ArgumentCaptor.forClass(GoalItem.class);
        verify(goalItemMapper).insert(insert.capture());
        assertThat(insert.getValue().getTitle()).isEqualTo("新加一项");
        assertThat(insert.getValue().getDone()).isFalse();

        // 3) 没出现在提交里的旧项被删掉
        verify(goalItemMapper).deleteBatchIds(List.of(501L));
    }

    // ---------- 复制（打卡 / 改期）----------

    @Test
    @DisplayName("打卡接明天：只复制「每天重复」的项，勾选重置")
    void copyRepeatingOnlyTakesRepeatingItems() {
        when(goalItemMapper.selectList(any())).thenReturn(List.of(
                item(1L, GOAL_ID, true, true),
                item(2L, GOAL_ID, true, false)));

        service.copyRepeating(GOAL_ID, 200L);

        ArgumentCaptor<GoalItem> captor = ArgumentCaptor.forClass(GoalItem.class);
        verify(goalItemMapper, org.mockito.Mockito.times(1)).insert(captor.capture());
        assertThat(captor.getValue().getGoalId()).isEqualTo(200L);
        assertThat(captor.getValue().getDone()).isFalse();
        assertThat(captor.getValue().getRepeatDaily()).isTrue();
    }

    @Test
    @DisplayName("改期：整份复制（一次性的项也带过去），勾选重置")
    void copyAllTakesEverything() {
        when(goalItemMapper.selectList(any())).thenReturn(List.of(
                item(1L, GOAL_ID, true, true),
                item(2L, GOAL_ID, true, false)));

        service.copyAll(GOAL_ID, 200L);

        verify(goalItemMapper, org.mockito.Mockito.times(2)).insert(any(GoalItem.class));
    }

    @Test
    @DisplayName("进度：链断了（没有当前目标）就不查库")
    void progressSkipsEmptyInput() {
        assertThat(service.progress(List.of())).isEmpty();
        verify(goalItemMapper, never()).progressByGoalIds(any());
    }

    @Test
    @DisplayName("展开邀请里的清单：全部未勾")
    void createAllStartsUnchecked() {
        service.createAll(GOAL_ID, List.of(new GoalItemRequest(null, "背单词", false, false, true)));

        ArgumentCaptor<GoalItem> captor = ArgumentCaptor.forClass(GoalItem.class);
        verify(goalItemMapper).insert(captor.capture());
        assertThat(captor.getValue().getDone()).isFalse();
        assertThat(captor.getValue().getSortOrder()).isZero();
    }

    // ---------- 工具 ----------

    private Goal goal(LocalDate dueDate) {
        Goal goal = new Goal();
        goal.setId(GOAL_ID);
        goal.setSupervisedId(OWNER);
        goal.setSupervisorId(SUPERVISOR);
        goal.setTitle("背单词");
        goal.setDueDate(dueDate);
        goal.setStatus(GoalStatus.ACTIVE);
        return goal;
    }

    private GoalItem item(Long id, Long goalId, boolean done) {
        return item(id, goalId, done, false);
    }

    private GoalItem item(Long id, Long goalId, boolean done, boolean repeatDaily) {
        GoalItem item = new GoalItem();
        item.setId(id);
        item.setGoalId(goalId);
        item.setTitle("背单词");
        item.setImportant(false);
        item.setUrgent(false);
        item.setRepeatDaily(repeatDaily);
        item.setDone(done);
        item.setSortOrder(0);
        return item;
    }
}
