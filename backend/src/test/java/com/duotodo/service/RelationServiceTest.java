package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.PushTemplate;
import com.duotodo.domain.EventRaised;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.MyRelationsView;
import com.duotodo.dto.RelationView;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.Invitation;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.InvitationMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
import org.springframework.context.ApplicationEventPublisher;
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
    private CompletionMapper completionMapper;

    @Mock
    private UserPushQuotaMapper userPushQuotaMapper;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private EventMapper eventMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private InvitationService invitationService;

    @Mock
    private GoalService goalService;

    private RelationService relationService;

    @BeforeEach
    void setUp() {
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        AppProperties appProperties = new AppProperties();
        appProperties.getContract().setImmunityDays(7);
        relationService = new RelationService(invitationMapper, relationMapper, userPushQuotaMapper, goalMapper, completionMapper,
                eventMapper, sysUserMapper, invitationService, goalService,
                org.mockito.Mockito.mock(GoalItemService.class),
                org.mockito.Mockito.mock(GoalNoteService.class),
                new AvatarUrlResolver(), appProperties, eventPublisher, fixed);
        when(invitationService.load(CODE)).thenReturn(invitation());
        when(invitationMapper.markUsed(CODE, SUPERVISOR_ID)).thenReturn(1);
        when(relationMapper.nextGeneration(any(), any())).thenReturn(1);
        when(relationMapper.insert(any(Relation.class))).thenAnswer(invocation -> {
            invocation.<Relation>getArgument(0);
            return 1;
        });
        when(goalMapper.insert(any(Goal.class))).thenAnswer(invocation -> {
            invocation.<Goal>getArgument(0).setId(100L);
            return 1;
        });
    }

    // ---------- 接受邀请 ----------

    @Test
    @DisplayName("接受邀请：建关系 + 建初始目标 + 两个模板各 +1 额度")
    void acceptCreatesRelationAndGoal() {
        when(userPushQuotaMapper.countOrZero(SUPERVISOR_ID, PushTemplate.DAILY)).thenReturn(1);

        RelationView view = relationService.accept(SUPERVISOR_ID, CODE, true, true);

        assertThat(view.supervisedId()).isEqualTo(SUPERVISED_ID);
        assertThat(view.supervisorId()).isEqualTo(SUPERVISOR_ID);
        assertThat(view.status()).isEqualTo(RelationStatus.ACTIVE);
        // 返回的是监督者自己的 daily 余额，不是关系上的字段
        assertThat(view.remainingCount()).isEqualTo(1);

        // 一次点击两个模板，各加各的
        verify(userPushQuotaMapper).increment(SUPERVISOR_ID, PushTemplate.DAILY.getKey());
        verify(userPushQuotaMapper).increment(SUPERVISOR_ID, PushTemplate.BREAK.getKey());

        ArgumentCaptor<Relation> relationCaptor = ArgumentCaptor.forClass(Relation.class);
        verify(relationMapper).insert(relationCaptor.capture());
        assertThat(relationCaptor.getValue().getSupervisedId()).isEqualTo(SUPERVISED_ID);
        assertThat(relationCaptor.getValue().getSupervisorId()).isEqualTo(SUPERVISOR_ID);
        assertThat(relationCaptor.getValue().getStatus()).isEqualTo(RelationStatus.ACTIVE);
        // 旧列已退役，只负责满足 NOT NULL

        ArgumentCaptor<Goal> goalCaptor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).insert(goalCaptor.capture());
        assertThat(goalCaptor.getValue().getTitle()).isEqualTo("背单词");
        assertThat(goalCaptor.getValue().getDueDate()).isEqualTo(LocalDate.of(2026, 11, 14));
        assertThat(goalCaptor.getValue().getStatus()).isEqualTo(GoalStatus.ACTIVE);
    }

    @Test
    @DisplayName("接受邀请：给被监督者写一条「已接受」，收件人是他自己")
    void acceptAnnouncesToSupervised() {
        relationService.accept(SUPERVISOR_ID, CODE, true, true);

        ArgumentCaptor<Event> eventCaptor = ArgumentCaptor.forClass(Event.class);
        verify(eventMapper).insert(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getType()).isEqualTo(EventType.INVITATION_ACCEPTED);
        assertThat(eventCaptor.getValue().getReceiverId()).isEqualTo(SUPERVISED_ID);
        assertThat(eventCaptor.getValue().getGoalId()).isEqualTo(100L);

        ArgumentCaptor<EventRaised> raisedCaptor = ArgumentCaptor.forClass(EventRaised.class);
        verify(eventPublisher).publishEvent(raisedCaptor.capture());
        assertThat(raisedCaptor.getValue().receiverId()).isEqualTo(SUPERVISED_ID);
        assertThat(raisedCaptor.getValue().template()).isEqualTo(PushTemplate.DAILY);
    }

    @Test
    @DisplayName("断卡后重新接受：新代次 = 上一代 + 1，连胜归零，再送一张豁免")
    void acceptAfterBreakStartsNewGeneration() {
        when(relationMapper.nextGeneration(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(2);
        // 上一代已经 BROKEN，所以 selectByPair（ACTIVE）查不到
        when(relationMapper.selectByPair(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE))
                .thenReturn(null);

        relationService.accept(SUPERVISOR_ID, CODE, false, false);

        ArgumentCaptor<Relation> captor = ArgumentCaptor.forClass(Relation.class);
        verify(relationMapper).insert(captor.capture());
        Relation saved = captor.getValue();
        assertThat(saved.getGeneration()).isEqualTo(2);
        assertThat(saved.getStreakCount()).isZero();
        assertThat(saved.getConsecutivePostpones()).isZero();
        // 新关系送一张 7 天豁免
        assertThat(saved.getImmunityExpiresAt()).isEqualTo(NOW.plusDays(7));
    }

    @Test
    @DisplayName("同一对已有 ACTIVE 关系：再接受一个邀请 → 42205")
    void acceptRejectedWhenActiveRelationExists() {
        when(relationMapper.selectByPair(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE))
                .thenReturn(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE));

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RELATION_ALREADY_EXISTS);
    }

    @Test
    @DisplayName("只授权了日常：断卡额度不加，daily 照样 +1")
    void acceptGrantsOnlyDaily() {
        relationService.accept(SUPERVISOR_ID, CODE, true, false);

        verify(userPushQuotaMapper).increment(SUPERVISOR_ID, PushTemplate.DAILY.getKey());
        verify(userPushQuotaMapper, never()).increment(SUPERVISOR_ID, PushTemplate.BREAK.getKey());
    }

    @Test
    @DisplayName("用户拒绝微信授权：关系照样建立，但没有额度")
    void acceptWithoutGrantHasNoQuota() {
        RelationView view = relationService.accept(SUPERVISOR_ID, CODE, false, false);

        assertThat(view.remainingCount()).isZero();
        verify(userPushQuotaMapper, never()).increment(any(), any());
    }

    @Test
    @DisplayName("自己接受自己发的邀请 → 42204")
    void cannotSuperviseSelf() {
        assertThatThrownBy(() -> relationService.accept(SUPERVISED_ID, CODE, true, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.CANNOT_SUPERVISE_SELF);
    }

    @Test
    @DisplayName("并发接受：邀请码已被别人抢走 → 40902")
    void invitationAlreadyClaimed() {
        when(invitationMapper.markUsed(CODE, SUPERVISOR_ID)).thenReturn(0);

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_ALREADY_USED);
    }

    @Test
    @DisplayName("同一对人之间已有关系 → 42205")
    void relationAlreadyExists() {
        when(relationMapper.insert(any(Relation.class))).thenThrow(new DuplicateKeyException("dup"));

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RELATION_ALREADY_EXISTS);
    }

    @Test
    @DisplayName("同一监督者重复接受：返回现有关系，不再加额度 / 建目标 / 发事件")
    void acceptTwiceIsIdempotent() {
        Invitation used = invitation();
        used.setUsedBy(SUPERVISOR_ID);
        when(invitationService.load(CODE)).thenReturn(used);
        when(relationMapper.selectByPair(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE))
                .thenReturn(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE));
        when(userPushQuotaMapper.countOrZero(SUPERVISOR_ID, PushTemplate.DAILY)).thenReturn(1);
        when(goalService.currentGoalView(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(goalView("背单词"));

        RelationView view = relationService.accept(SUPERVISOR_ID, CODE, true, true);

        assertThat(view.status()).isEqualTo(RelationStatus.ACTIVE);
        assertThat(view.remainingCount()).isEqualTo(1);
        assertThat(view.initialGoal().title()).isEqualTo("背单词");

        verify(relationMapper, never()).insert(any(Relation.class));
        verify(userPushQuotaMapper, never()).increment(any(), any());
        verify(goalMapper, never()).insert(any(Goal.class));
        verify(eventMapper, never()).insert(any(Event.class));
    }

    @Test
    @DisplayName("我接受过但关系已结束：重复接受 → 40907，提示重新邀请")
    void acceptEndedInvitation() {
        Invitation used = invitation();
        used.setUsedBy(SUPERVISOR_ID);
        when(invitationService.load(CODE)).thenReturn(used);
        when(relationMapper.selectByPair(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE)).thenReturn(null);

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_RELATION_ENDED);
    }

    @Test
    @DisplayName("邀请码不可用（不存在/过期）→ 直接抛出")
    void unusableInvitation() {
        when(invitationService.load(CODE)).thenThrow(new BusinessException(ErrorCode.INVITATION_EXPIRED));

        assertThatThrownBy(() -> relationService.accept(SUPERVISOR_ID, CODE, true, true))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_EXPIRED);
    }

    // ---------- 解散关系 ----------

    @Test
    @DisplayName("被监督者解散关系：状态置为已解散、进行中的目标终止、额度不动")
    void dissolveBySupervised() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID))
                .thenReturn(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE));

        relationService.dissolve(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID);

        verify(relationMapper).dissolve(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.DISSOLVED,
                RelationStatus.ACTIVE);
        ArgumentCaptor<Goal> goalCaptor = ArgumentCaptor.forClass(Goal.class);
        verify(goalMapper).update(goalCaptor.capture(), any(LambdaUpdateWrapper.class));
        assertThat(goalCaptor.getValue().getStatus()).isEqualTo(GoalStatus.TERMINATED);
    }

    @Test
    @DisplayName("监督者停止监督：同样解散，额度不动")
    void dissolveBySupervisor() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID))
                .thenReturn(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE));

        relationService.dissolve(SUPERVISOR_ID, SUPERVISED_ID, SUPERVISOR_ID);

        verify(relationMapper).dissolve(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.DISSOLVED,
                RelationStatus.ACTIVE);
    }

    @Test
    @DisplayName("非关系成员解散 → 40301")
    void dissolveByStranger() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID))
                .thenReturn(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE));

        assertThatThrownBy(() -> relationService.dissolve(99L, SUPERVISED_ID, SUPERVISOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.NOT_RELATION_MEMBER);
    }

    @Test
    @DisplayName("解散不存在的关系 → 40401")
    void dissolveMissingRelation() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(null);

        assertThatThrownBy(() -> relationService.dissolve(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RELATION_NOT_FOUND);
    }

    @Test
    @DisplayName("重复解散 → 40903")
    void dissolveTwice() {
        when(relationMapper.selectLatestByPair(SUPERVISED_ID, SUPERVISOR_ID))
                .thenReturn(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.DISSOLVED));

        assertThatThrownBy(() -> relationService.dissolve(SUPERVISED_ID, SUPERVISED_ID, SUPERVISOR_ID))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RELATION_DISSOLVED);
    }

    // ---------- 我的关系列表 ----------

    @Test
    @DisplayName("没有关系时两组都是空列表")
    void listMyRelationsEmpty() {
        when(relationMapper.selectBySupervisedId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        when(relationMapper.selectBySupervisorId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());

        MyRelationsView view = relationService.listMyRelations(SUPERVISED_ID);

        assertThat(view.asSupervised()).isEmpty();
        assertThat(view.asSupervisor()).isEmpty();
    }

    @Test
    @DisplayName("我作为被监督者：返回对方昵称与我的当前目标")
    void listMyRelationsAsSupervised() {
        when(relationMapper.selectBySupervisedId(SUPERVISED_ID, RelationStatus.ACTIVE))
                .thenReturn(List.of(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE)));
        when(relationMapper.selectBySupervisorId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user(SUPERVISOR_ID, "小明", "http://a")));
        when(goalService.currentGoalView(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(goalView("背单词"));

        MyRelationsView view = relationService.listMyRelations(SUPERVISED_ID);

        assertThat(view.asSupervised()).hasSize(1);
        assertThat(view.asSupervised().get(0).supervisorNickname()).isEqualTo("小明");
        assertThat(view.asSupervised().get(0).supervisorAvatarUrl()).isEqualTo("http://a");
        assertThat(view.asSupervised().get(0).currentGoal().title()).isEqualTo("背单词");
        assertThat(view.asSupervisor()).isEmpty();
    }

    @Test
    @DisplayName("断卡的关系出现在 broken 里：只读，能看出是哪一代断了")
    void listMyRelationsIncludesBroken() {
        when(relationMapper.selectBySupervisedId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        when(relationMapper.selectBySupervisorId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        Relation broken = relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.BROKEN);
        broken.setGeneration(2);
        broken.setStreakCount(6);
        when(relationMapper.selectByStatusForUser(SUPERVISED_ID, RelationStatus.BROKEN))
                .thenReturn(List.of(broken));
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user(SUPERVISOR_ID, "小明", "")));

        MyRelationsView view = relationService.listMyRelations(SUPERVISED_ID);

        assertThat(view.broken()).hasSize(1);
        assertThat(view.broken().get(0).generation()).isEqualTo(2);
        assertThat(view.broken().get(0).streakCount()).isEqualTo(6);
        // 我是被监督者：对方是监督者
        assertThat(view.broken().get(0).iAmSupervised()).isTrue();
        assertThat(view.broken().get(0).counterpartNickname()).isEqualTo("小明");
    }

    @Test
    @DisplayName("我作为监督者：返回对方目标、剩余额度、未读数与对方多久没打卡")
    void listMyRelationsAsSupervisor() {
        when(relationMapper.selectBySupervisedId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        when(relationMapper.selectBySupervisorId(SUPERVISED_ID, RelationStatus.ACTIVE))
                .thenReturn(List.of(relation(SUPERVISED_ID, SUPERVISED_ID, RelationStatus.ACTIVE)));
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user(SUPERVISED_ID, "小红", "")));
        when(goalService.currentGoalView(SUPERVISED_ID, SUPERVISED_ID)).thenReturn(goalView("跑步"));
        when(eventMapper.countUnread(SUPERVISED_ID, SUPERVISED_ID)).thenReturn(2L);
        when(completionMapper.selectLastCompletedAt(SUPERVISED_ID, SUPERVISED_ID))
                .thenReturn(NOW.minusDays(3).withHour(9));
        // 额度是按用户记的：这个用户作为监督者的 daily 余额
        when(userPushQuotaMapper.countOrZero(SUPERVISED_ID, PushTemplate.DAILY)).thenReturn(3);

        MyRelationsView view = relationService.listMyRelations(SUPERVISED_ID);

        assertThat(view.asSupervisor()).hasSize(1);
        assertThat(view.asSupervisor().get(0).supervisedNickname()).isEqualTo("小红");
        assertThat(view.asSupervisor().get(0).currentGoal().title()).isEqualTo("跑步");
        assertThat(view.asSupervisor().get(0).remainingCount()).isEqualTo(3);
        assertThat(view.asSupervisor().get(0).unreadCount()).isEqualTo(2L);
        assertThat(view.asSupervisor().get(0).daysSinceLastCheckin()).isEqualTo(3);
    }

    @Test
    @DisplayName("对方从未打卡：daysSinceLastCheckin 为 null")
    void listMyRelationsNeverCheckedIn() {
        when(relationMapper.selectBySupervisedId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        when(relationMapper.selectBySupervisorId(SUPERVISED_ID, RelationStatus.ACTIVE))
                .thenReturn(List.of(relation(SUPERVISED_ID, SUPERVISED_ID, RelationStatus.ACTIVE)));
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user(SUPERVISED_ID, "小红", "")));
        when(goalService.currentGoalView(SUPERVISED_ID, SUPERVISED_ID)).thenReturn(null);
        when(completionMapper.selectLastCompletedAt(SUPERVISED_ID, SUPERVISED_ID)).thenReturn(null);

        MyRelationsView view = relationService.listMyRelations(SUPERVISED_ID);

        assertThat(view.asSupervisor().get(0).daysSinceLastCheckin()).isNull();
    }

    @Test
    @DisplayName("链断过（没有进行中的目标）：currentGoal 为 null")
    void listMyRelationsWithBrokenChain() {
        when(relationMapper.selectBySupervisedId(SUPERVISED_ID, RelationStatus.ACTIVE))
                .thenReturn(List.of(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE)));
        when(relationMapper.selectBySupervisorId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        when(sysUserMapper.selectList(any())).thenReturn(List.of(user(SUPERVISOR_ID, "小明", "")));
        when(goalService.currentGoalView(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(null);

        MyRelationsView view = relationService.listMyRelations(SUPERVISED_ID);

        assertThat(view.asSupervised().get(0).currentGoal()).isNull();
    }

    @Test
    @DisplayName("对方资料查不到：用默认昵称，不报错")
    void listMyRelationsWithMissingProfile() {
        when(relationMapper.selectBySupervisedId(SUPERVISED_ID, RelationStatus.ACTIVE))
                .thenReturn(List.of(relation(SUPERVISED_ID, SUPERVISOR_ID, RelationStatus.ACTIVE)));
        when(relationMapper.selectBySupervisorId(SUPERVISED_ID, RelationStatus.ACTIVE)).thenReturn(List.of());
        when(sysUserMapper.selectList(any())).thenReturn(List.of());
        when(goalService.currentGoalView(SUPERVISED_ID, SUPERVISOR_ID)).thenReturn(null);

        MyRelationsView view = relationService.listMyRelations(SUPERVISED_ID);

        assertThat(view.asSupervised().get(0).supervisorNickname()).isEqualTo("微信用户");
        assertThat(view.asSupervised().get(0).supervisorAvatarUrl()).isEmpty();
    }

    private Relation relation(Long supervisedId, Long supervisorId, RelationStatus status) {
        Relation relation = new Relation();
        relation.setSupervisedId(supervisedId);
        relation.setSupervisorId(supervisorId);
        relation.setGeneration(1);
        relation.setStatus(status);
        // 库里这两列 NOT NULL DEFAULT 0；测试里造对象也要给值，否则 service 拆箱会 NPE
        relation.setStreakCount(0);
        relation.setConsecutivePostpones(0);
        return relation;
    }

    private Goal goal(Long supervisedId, Long supervisorId, String title) {
        Goal goal = new Goal();
        goal.setId(100L);
        goal.setSupervisedId(supervisedId);
        goal.setSupervisorId(supervisorId);
        goal.setTitle(title);
        goal.setDueDate(LocalDate.of(2026, 11, 14));
        goal.setStatus(GoalStatus.ACTIVE);
        return goal;
    }

    private com.duotodo.dto.GoalView goalView(String title) {
        return com.duotodo.dto.GoalView.from(goal(SUPERVISED_ID, SUPERVISOR_ID, title));
    }

    private SysUser user(Long id, String nickname, String avatarUrl) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setNickname(nickname);
        user.setAvatarUrl(avatarUrl);
        return user;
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
