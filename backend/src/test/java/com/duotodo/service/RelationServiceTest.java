package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.RelationView;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Invitation;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.InvitationMapper;
import com.duotodo.mapper.RelationMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RelationServiceTest {

    private static final String CODE = "0123456789abcdef01234567";
    private static final Long SUPERVISED_ID = 7L;
    private static final Long SUPERVISOR_ID = 9L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 14, 10, 0);

    @Mock
    private InvitationMapper invitationMapper;

    @Mock
    private RelationMapper relationMapper;

    @Mock
    private GoalMapper goalMapper;

    @Mock
    private InvitationService invitationService;

    private RelationService relationService;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        relationService = new RelationService(invitationMapper, relationMapper, goalMapper, invitationService, fixed);
        when(invitationService.loadUsable(CODE)).thenReturn(invitation());
        when(invitationMapper.markUsed(CODE, SUPERVISOR_ID)).thenReturn(1);
        when(relationMapper.insert(any(Relation.class))).thenAnswer(invocation -> {
            invocation.<Relation>getArgument(0);
            return 1;
        });
        when(goalMapper.insert(any(Goal.class))).thenAnswer(invocation -> {
            invocation.<Goal>getArgument(0).setId(100L);
            return 1;
        });
    }

    @Test
    @DisplayName("接受邀请：建关系 + 建初始目标 + 初始额度 1")
    void acceptCreatesRelationAndGoal() {
        RelationView view = relationService.accept(SUPERVISOR_ID, CODE, true);

        assertThat(view.supervisedId()).isEqualTo(SUPERVISED_ID);
        assertThat(view.supervisorId()).isEqualTo(SUPERVISOR_ID);
        assertThat(view.status()).isEqualTo(RelationStatus.ACTIVE);
        assertThat(view.remainingCount()).isEqualTo(1);

        ArgumentCaptor<Relation> relationCaptor = ArgumentCaptor.forClass(Relation.class);
        verify(relationMapper).insert(relationCaptor.capture());
        assertThat(relationCaptor.getValue().getSupervisedId()).isEqualTo(SUPERVISED_ID);
        assertThat(relationCaptor.getValue().getSupervisorId()).isEqualTo(SUPERVISOR_ID);
        assertThat(relationCaptor.getValue().getStatus()).isEqualTo(RelationStatus.ACTIVE);

        ArgumentCaptor<Goal> goalCaptor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).insert(goalCaptor.capture());
        assertThat(goalCaptor.getValue().getTitle()).isEqualTo("背单词");
        assertThat(goalCaptor.getValue().getDueDate()).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(goalCaptor.getValue().getStatus()).isEqualTo(GoalStatus.ACTIVE);
    }

    @Test
    @DisplayName("用户拒绝微信授权：关系照样建立，但没有初始额度")
    void acceptWithoutGrantHasNoQuota() {
        RelationView view = relationService.accept(SUPERVISOR_ID, CODE, false);

        assertThat(view.remainingCount()).isZero();
    }

    @Test
    @DisplayName("自己接受自己发的邀请 → 42204")
    void cannotSuperviseSelf() {
        assertThatThrownBy(() -> relationService.accept(SUPERVISED_ID, CODE, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.CANNOT_SUPERVISE_SELF);
    }

    @Test
    @DisplayName("并发接受：邀请码已被别人抢走 → 40902")
    void invitationAlreadyClaimed() {
        when(invitationMapper.markUsed(CODE, SUPERVISOR_ID)).thenReturn(0);

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_ALREADY_USED);
    }

    @Test
    @DisplayName("同一对人之间已有关系 → 42205")
    void relationAlreadyExists() {
        when(relationMapper.insert(any(Relation.class))).thenThrow(new DuplicateKeyException("dup"));

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RELATION_ALREADY_EXISTS);
    }

    @Test
    @DisplayName("邀请码不可用（不存在/过期）→ 直接抛出")
    void unusableInvitation() {
        when(invitationService.loadUsable(CODE)).thenThrow(new BusinessException(ErrorCode.INVITATION_EXPIRED));

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_EXPIRED);
    }

    private Invitation invitation() {
        Invitation invitation = new Invitation();
        invitation.setCode(CODE);
        invitation.setSupervisedId(SUPERVISED_ID);
        invitation.setGoalTitle("背单词");
        invitation.setExpiresAt(NOW.plusDays(7));
        return invitation;
    }
}
