package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.PushTemplate;
import com.duotodo.dto.InvitationCodeView;
import com.duotodo.dto.InvitationView;
import com.duotodo.entity.Invitation;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.InvitationMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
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
class InvitationServiceTest {

    private static final String CODE = "0123456789abcdef01234567";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 14, 10, 0);

    @Mock
    private InvitationMapper invitationMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private UserPushQuotaMapper userPushQuotaMapper;

    @Mock
    private RelationMapper relationMapper;

    @Mock
    private InvitationCodeGenerator codeGenerator;

    private InvitationService invitationService;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        appProperties.getInvite().setExpireDays(1);
        Clock fixed = Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        invitationService = new InvitationService(invitationMapper, sysUserMapper, userPushQuotaMapper,
                relationMapper, codeGenerator, new AvatarUrlResolver(), new ObjectMapper(), appProperties, fixed);
        when(codeGenerator.generate()).thenReturn(CODE);
    }

    @Test
    @DisplayName("生成邀请码：写入目标与有效期（到次日 00:00，即仅当天有效）")
    void createStoresGoalAndExpiry() {
        InvitationCodeView view = invitationService.create(7L, "背单词", List.of(), false, false);

        assertThat(view.code()).isEqualTo(CODE);
        assertThat(view.goalTitle()).isEqualTo("背单词");
        assertThat(view.expiresAt()).isEqualTo(LocalDate.of(2026, 11, 15).atStartOfDay());

        ArgumentCaptor<Invitation> captor = ArgumentCaptor.forClass(Invitation.class);
        org.mockito.Mockito.verify(invitationMapper).insert(captor.capture());
        assertThat(captor.getValue().getSupervisedId()).isEqualTo(7L);
        assertThat(captor.getValue().getGoalTitle()).isEqualTo("背单词");
        // 没填清单就不写 JSON，接受时自然展开成 0 项
        assertThat(captor.getValue().getItemsJson()).isNull();
    }

    @Test
    @DisplayName("生成邀请码：填了清单就序列化进去，接受时能还原")
    void createStoresItems() {
        when(invitationMapper.insert(any(Invitation.class))).thenReturn(1);

        invitationService.create(7L, "背单词", List.of(
                new com.duotodo.dto.GoalItemRequest(null, "听力", false, true, true)), false, false);

        ArgumentCaptor<Invitation> captor = ArgumentCaptor.forClass(Invitation.class);
        org.mockito.Mockito.verify(invitationMapper).insert(captor.capture());
        assertThat(captor.getValue().getItemsJson()).contains("听力");

        List<com.duotodo.dto.GoalItemRequest> restored = invitationService.itemsOf(captor.getValue());
        assertThat(restored).hasSize(1);
        assertThat(restored.get(0).title()).isEqualTo("听力");
        assertThat(restored.get(0).urgent()).isTrue();
        assertThat(restored.get(0).repeatDaily()).isTrue();
    }

    @Test
    @DisplayName("邀请里的清单坏了 → 当成空清单，不能让人建不了关系")
    void brokenItemsJsonIsTreatedAsEmpty() {
        Invitation invitation = new Invitation();
        invitation.setItemsJson("{ this is not json");

        assertThat(invitationService.itemsOf(invitation)).isEmpty();
    }

    @Test
    @DisplayName("没有清单的邀请 → itemsOf 返回空列表")
    void nullItemsJsonIsEmpty() {
        Invitation invitation = new Invitation();

        assertThat(invitationService.itemsOf(invitation)).isEmpty();
    }

    @Test
    @DisplayName("撞码时换一个新码重试")
    void createRetriesOnDuplicateCode() {
        when(invitationMapper.insert(any(Invitation.class)))
                .thenThrow(new DuplicateKeyException("dup"))
                .thenReturn(1);

        InvitationCodeView view = invitationService.create(7L, "背单词", List.of(), false, false);

        assertThat(view.code()).isEqualTo(CODE);
        org.mockito.Mockito.verify(invitationMapper, org.mockito.Mockito.times(2)).insert(any(Invitation.class));
    }

    @Test
    @DisplayName("生成邀请码：两个模板授权就各加一次额度")
    void createGrantsQuota() {
        invitationService.create(7L, "背单词", List.of(), true, true);

        verify(userPushQuotaMapper).increment(7L, PushTemplate.DAILY.getKey());
        verify(userPushQuotaMapper).increment(7L, PushTemplate.BREAK.getKey());
    }

    @Test
    @DisplayName("查邀请码：返回邀请人的昵称与目标")
    void findReturnsInviterProfile() {
        when(invitationMapper.selectById(CODE)).thenReturn(invitation(NOW.plusDays(7)));
        SysUser inviter = new SysUser();
        inviter.setId(7L);
        inviter.setNickname("小明");
        inviter.setAvatarUrl("http://avatar");
        when(sysUserMapper.selectById(7L)).thenReturn(inviter);

        InvitationView view = invitationService.find(CODE, 9L);

        assertThat(view.nickname()).isEqualTo("小明");
        assertThat(view.avatarUrl()).isEqualTo("http://avatar");
        assertThat(view.goalTitle()).isEqualTo("背单词");
        assertThat(view.joined()).isFalse();
    }

    @Test
    @DisplayName("校验可用：未使用且没过期 → 原样返回")
    void requireUsablePasses() {
        Invitation invitation = invitation(NOW.plusDays(1));

        assertThat(invitationService.requireUsable(invitation)).isSameAs(invitation);
    }

    @Test
    @DisplayName("校验可用：已被别人占用 → 40902")
    void requireUsableRejectsUsed() {
        Invitation invitation = invitation(NOW.plusDays(1));
        invitation.setUsedBy(9L);

        assertThatThrownBy(() -> invitationService.requireUsable(invitation))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_ALREADY_USED);
    }

    @Test
    @DisplayName("校验可用：已过期 → 40905")
    void requireUsableRejectsExpired() {
        Invitation invitation = invitation(NOW.minusMinutes(1));

        assertThatThrownBy(() -> invitationService.requireUsable(invitation))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_EXPIRED);
    }

    @Test
    @DisplayName("清理过期邀请码：调 mapper，返回删除数")
    void cleanupExpired() {
        when(invitationMapper.deleteExpiredUnused(NOW)).thenReturn(3);

        assertThat(invitationService.cleanupExpired()).isEqualTo(3);

        verify(invitationMapper).deleteExpiredUnused(NOW);
    }

    @Test
    @DisplayName("查邀请码：不存在 → 40404")
    void findMissing() {
        when(invitationMapper.selectById(CODE)).thenReturn(null);

        assertThatThrownBy(() -> invitationService.find(CODE, 9L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_NOT_FOUND);
    }

    @Test
    @DisplayName("查邀请码：被**别人**用过 → 40902")
    void findUsedByOther() {
        Invitation invitation = invitation(NOW.plusDays(7));
        invitation.setUsedBy(9L);
        when(invitationMapper.selectById(CODE)).thenReturn(invitation);

        assertThatThrownBy(() -> invitationService.find(CODE, 99L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_ALREADY_USED);
    }

    @Test
    @DisplayName("查邀请码：我接受过且关系仍在 → joined=true，前端直接回首页")
    void findJoinedInvitation() {
        Invitation invitation = invitation(NOW.plusDays(7));
        invitation.setUsedBy(9L);
        when(invitationMapper.selectById(CODE)).thenReturn(invitation);
        when(relationMapper.selectByPair(7L, 9L, RelationStatus.ACTIVE))
                .thenReturn(new Relation());

        InvitationView view = invitationService.find(CODE, 9L);

        assertThat(view.joined()).isTrue();
    }

    @Test
    @DisplayName("查邀请码：我接受过但关系已结束 → 40907，提示重新邀请")
    void findJoinedInvitationButRelationEnded() {
        Invitation invitation = invitation(NOW.plusDays(7));
        invitation.setUsedBy(9L);
        when(invitationMapper.selectById(CODE)).thenReturn(invitation);
        when(relationMapper.selectByPair(7L, 9L, RelationStatus.ACTIVE)).thenReturn(null);

        assertThatThrownBy(() -> invitationService.find(CODE, 9L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_RELATION_ENDED);
    }

    @Test
    @DisplayName("查邀请码：已过期 → 40905")
    void findExpiredInvitation() {
        when(invitationMapper.selectById(CODE)).thenReturn(invitation(NOW.minusMinutes(1)));

        assertThatThrownBy(() -> invitationService.find(CODE, 9L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVITATION_EXPIRED);
    }

    @Test
    @DisplayName("查邀请码：邀请人已不存在 → 用默认昵称，不报错")
    void findWithMissingInviter() {
        when(invitationMapper.selectById(CODE)).thenReturn(invitation(NOW.plusDays(7)));
        when(sysUserMapper.selectById(7L)).thenReturn(null);

        InvitationView view = invitationService.find(CODE, 9L);

        assertThat(view.nickname()).isEqualTo("微信用户");
        assertThat(view.avatarUrl()).isEmpty();
    }

    private Invitation invitation(LocalDateTime expiresAt) {
        Invitation invitation = new Invitation();
        invitation.setCode(CODE);
        invitation.setSupervisedId(7L);
        invitation.setGoalTitle("背单词");
        invitation.setExpiresAt(expiresAt);
        return invitation;
    }
}
