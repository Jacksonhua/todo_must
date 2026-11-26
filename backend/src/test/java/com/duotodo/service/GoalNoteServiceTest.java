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
import com.duotodo.dto.GoalNoteView;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalNote;
import com.duotodo.entity.GoalStatus;
import com.duotodo.mapper.GoalNoteMapper;
import java.time.Clock;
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
class GoalNoteServiceTest {

    private static final Long OWNER = 7L;
    private static final Long SUPERVISOR = 9L;
    private static final Long GOAL_ID = 100L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 14, 10, 0);

    @Mock
    private GoalNoteMapper goalNoteMapper;

    @Mock
    private GoalAccess goalAccess;

    private GoalNoteService service;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        service = new GoalNoteService(goalNoteMapper, goalAccess, fixed);
    }

    @Test
    @DisplayName("写留言：双方都能写，只落 goal_note 一条记录")
    void bothSidesCanWrite() {
        when(goalAccess.requireMember(SUPERVISOR, GOAL_ID)).thenReturn(goal());

        GoalNoteView view = service.create(SUPERVISOR, GOAL_ID, "  你今天怎么还没动  ");

        assertThat(view.content()).isEqualTo("你今天怎么还没动");
        assertThat(view.mine()).isTrue();
        assertThat(view.readAt()).isNull();

        ArgumentCaptor<GoalNote> captor = ArgumentCaptor.forClass(GoalNote.class);
        verify(goalNoteMapper).insert(captor.capture());
        assertThat(captor.getValue().getAuthorId()).isEqualTo(SUPERVISOR);
        assertThat(captor.getValue().getGoalId()).isEqualTo(GOAL_ID);
    }

    @Test
    @DisplayName("写留言：段外的人不能写 → 40301")
    void strangerCannotWrite() {
        when(goalAccess.requireMember(99L, GOAL_ID))
                .thenThrow(new BusinessException(ErrorCode.NOT_RELATION_MEMBER));

        assertThatThrownBy(() -> service.create(99L, GOAL_ID, "我插一句"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);

        verify(goalNoteMapper, never()).insert(any(GoalNote.class));
    }

    @Test
    @DisplayName("写留言：**绝不**碰事件和额度（这是最容易被后来人破坏的一条）")
    void writingANoteHasNoBusinessConsequence() {
        when(goalAccess.requireMember(OWNER, GOAL_ID)).thenReturn(goal());

        service.create(OWNER, GOAL_ID, "跑完了，挺爽");

        // 只往 goal_note 写了一条，别的什么都没动
        verify(goalNoteMapper).insert(any(GoalNote.class));
        verify(goalNoteMapper, never()).markRead(any(), any(), any());
    }

    @Test
    @DisplayName("留言流：按时间正序，别人写的我这边 mine=false")
    void listMarksDirection() {
        GoalNote other = note(1L, SUPERVISOR, "加油");
        GoalNote mine = note(2L, OWNER, "好的");
        when(goalAccess.requireMember(OWNER, GOAL_ID)).thenReturn(goal());
        when(goalNoteMapper.selectList(any())).thenReturn(List.of(other, mine));

        List<GoalNoteView> views = service.list(OWNER, GOAL_ID);

        assertThat(views).hasSize(2);
        assertThat(views.get(0).mine()).isFalse();
        assertThat(views.get(1).mine()).isTrue();
    }

    @Test
    @DisplayName("留言视图：带上 readAt，发送者才能看到已读状态")
    void listCarriesReadAt() {
        GoalNote other = note(1L, SUPERVISOR, "加油");
        other.setReadAt(NOW.plusMinutes(3));
        when(goalAccess.requireMember(OWNER, GOAL_ID)).thenReturn(goal());
        when(goalNoteMapper.selectList(any())).thenReturn(List.of(other));

        List<GoalNoteView> views = service.list(OWNER, GOAL_ID);

        assertThat(views).hasSize(1);
        assertThat(views.get(0).readAt()).isEqualTo(NOW.plusMinutes(3));
    }

    @Test
    @DisplayName("打卡心得：空心得不落留言，免得流里多一条空泡")
    void blankCheckinNoteIsSkipped() {
        service.appendCheckinNote(GOAL_ID, OWNER, "   ");

        verify(goalNoteMapper, never()).insert(any(GoalNote.class));
    }

    @Test
    @DisplayName("打卡心得：有内容就落一条，作者是被监督者")
    void checkinNoteIsAppended() {
        service.appendCheckinNote(GOAL_ID, OWNER, "今天跑完真舒服");

        ArgumentCaptor<GoalNote> captor = ArgumentCaptor.forClass(GoalNote.class);
        verify(goalNoteMapper).insert(captor.capture());
        assertThat(captor.getValue().getAuthorId()).isEqualTo(OWNER);
        assertThat(captor.getValue().getContent()).isEqualTo("今天跑完真舒服");
    }

    @Test
    @DisplayName("标记已读：只标别人写给我的")
    void markReadOnlyTouchesOthersNotes() {
        when(goalAccess.requireMember(OWNER, GOAL_ID)).thenReturn(goal());

        service.markRead(OWNER, GOAL_ID);

        verify(goalNoteMapper).markRead(eq(GOAL_ID), eq(OWNER), any());
    }

    @Test
    @DisplayName("未读数：没有目标就不查库")
    void unreadSkipsEmptyInput() {
        assertThat(service.unreadCounts(List.of(), OWNER)).isEmpty();
        verify(goalNoteMapper, never()).countUnreadByGoalIds(any(), any());
    }

    // ---------- 工具 ----------

    private Goal goal() {
        Goal goal = new Goal();
        goal.setId(GOAL_ID);
        goal.setSupervisedId(OWNER);
        goal.setSupervisorId(SUPERVISOR);
        goal.setStatus(GoalStatus.ACTIVE);
        return goal;
    }

    private GoalNote note(Long id, Long authorId, String content) {
        GoalNote note = new GoalNote();
        note.setId(id);
        note.setGoalId(GOAL_ID);
        note.setAuthorId(authorId);
        note.setContent(content);
        note.setCreatedAt(NOW);
        return note;
    }
}
