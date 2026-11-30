package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.binarywang.wx.miniapp.api.WxMaMsgService;
import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.bean.WxMaSubscribeMessage;
import com.duotodo.common.AppProperties;
import com.duotodo.common.PushTemplate;

import com.duotodo.domain.EventRaised;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.PushLog;
import com.duotodo.entity.PushResult;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.PushLogMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
import com.duotodo.mapper.SysUserMapper;
import java.time.Clock;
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
import me.chanjar.weixin.common.error.WxError;
import me.chanjar.weixin.common.error.WxErrorException;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotifyServiceTest {

    private static final Long EVENT_ID = 300L;
    private static final Long SUPERVISED_ID = 7L;
    private static final Long SUPERVISOR_ID = 9L;
    private static final Long GOAL_ID = 100L;

    @Mock
    private UserPushQuotaMapper userPushQuotaMapper;

    @Mock
    private EventMapper eventMapper;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private GoalMapper goalMapper;

    @Mock
    private PushLogMapper pushLogMapper;

    @Mock
    private WxMaService wxMaService;

    @Mock
    private WxMaMsgService wxMaMsgService;

    private NotifyService notifyService;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        AppProperties.Subscribe daily = new AppProperties.Subscribe();
        daily.setTemplateId("template-1");
        appProperties.getWechat().getTemplates().put(PushTemplate.DAILY.getKey(), daily);
        Clock fixed = Clock.fixed(LocalDateTime.of(2026, 11, 14, 10, 0).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        notifyService = new NotifyService(userPushQuotaMapper, eventMapper, sysUserMapper, goalMapper,
                pushLogMapper, wxMaService, appProperties, fixed);

        when(wxMaService.getMsgService()).thenReturn(wxMaMsgService);
        when(sysUserMapper.selectById(SUPERVISOR_ID)).thenReturn(user(SUPERVISOR_ID, "小明", "o-receiver"));
        when(sysUserMapper.selectById(SUPERVISED_ID)).thenReturn(user(SUPERVISED_ID, "小红", "o-sender"));
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal("背单词"));
    }

    @Test
    @DisplayName("额度充足且发送成功：标记已推送")
    void pushMarksPushed() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey())).thenReturn(1);

        notifyService.push(raised());

        verify(wxMaMsgService).sendSubscribeMsg(any(WxMaSubscribeMessage.class));
        verify(eventMapper).markPushed(EVENT_ID);

        PushLog log = capturedLog();
        assertThat(log.getEventId()).isEqualTo(EVENT_ID);
        assertThat(log.getResult()).isEqualTo(PushResult.SUCCESS);
        assertThat(log.getTemplateId()).isEqualTo("template-1");
        assertThat(log.getErrorCode()).isNull();
    }

    @Test
    @DisplayName("额度不足：不发送、不标记，事件留在站内")
    void pushSkippedWhenNoQuota() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey())).thenReturn(0);

        notifyService.push(raised());

        verify(wxMaMsgService, never()).sendSubscribeMsg(any(WxMaSubscribeMessage.class));
        verify(eventMapper, never()).markPushed(any());

        PushLog log = capturedLog();
        assertThat(log.getResult()).isEqualTo(PushResult.SKIPPED_NO_QUOTA);
        assertThat(log.getTemplateId()).isNull();
    }

    @Test
    @DisplayName("发送失败：额度已扣不回补，但不标记已推送")
    void pushFailureKeepsQuotaSpent() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey())).thenReturn(1);
        doThrow(new WxErrorException(new WxError(43101, "用户未订阅"))).when(wxMaMsgService)
                .sendSubscribeMsg(any(WxMaSubscribeMessage.class));

        notifyService.push(raised());

        verify(eventMapper, never()).markPushed(any());
        // 额度已经扣掉了，且**不回补** —— 这是 ADR-0003 的核心
        verify(userPushQuotaMapper).decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey());

        PushLog log = capturedLog();
        assertThat(log.getResult()).isEqualTo(PushResult.FAILED);
        assertThat(log.getErrorCode()).isEqualTo(43101);
    }

    @Test
    @DisplayName("运行时异常（超时 / SDK 内部错误）：也写一行 FAILED，额度不回补")
    void pushRuntimeFailureWritesFailedLog() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey())).thenReturn(1);
        doThrow(new IllegalStateException("Read timed out")).when(wxMaMsgService)
                .sendSubscribeMsg(any(WxMaSubscribeMessage.class));

        notifyService.push(raised());

        verify(eventMapper, never()).markPushed(any());
        // 和业务错误一样：尝试过就扣，失败不回补（ADR-0003）
        verify(userPushQuotaMapper).decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey());

        PushLog log = capturedLog();
        assertThat(log.getResult()).isEqualTo(PushResult.FAILED);
        // 没有微信错误码可记，留空而不是编一个
        assertThat(log.getErrorCode()).isNull();
        // 真正尝试过，模板 id 要记下来
        assertThat(log.getTemplateId()).isEqualTo("template-1");
    }

    @Test
    @DisplayName("收件人是被监督者：模板里的「对方」是监督者，不是他自己")
    void senderIsCounterpartOfReceiver() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISED_ID, PushTemplate.DAILY.getKey())).thenReturn(1);

        notifyService.push(new EventRaised(EVENT_ID, SUPERVISED_ID, SUPERVISOR_ID, SUPERVISED_ID,
                EventType.INVITATION_ACCEPTED, GOAL_ID, PushTemplate.DAILY));

        ArgumentCaptor<WxMaSubscribeMessage> captor = ArgumentCaptor.forClass(WxMaSubscribeMessage.class);
        verify(wxMaMsgService).sendSubscribeMsg(captor.capture());
        // 模板字段固定：thing1 服务名称=目标，thing2 客户名称=对方昵称，
        // phrase3 当前状态，thing4 备注=时间
        WxMaSubscribeMessage.MsgData goal = captor.getValue().getData().get(1);
        assertThat(goal.getName()).isEqualTo("thing1");
        assertThat(goal.getValue()).isEqualTo("背单词");

        // thing2 = 对方昵称：这条推给被监督者，所以是接受邀请的监督者（小明）
        WxMaSubscribeMessage.MsgData nickname = captor.getValue().getData().get(0);
        assertThat(nickname.getName()).isEqualTo("thing2");
        assertThat(nickname.getValue()).isEqualTo("小明");

        WxMaSubscribeMessage.MsgData status = captor.getValue().getData().get(3);
        assertThat(status.getName()).isEqualTo("phrase3");
        assertThat(status.getValue()).isEqualTo("已接受");

        WxMaSubscribeMessage.MsgData time = captor.getValue().getData().get(2);
        assertThat(time.getName()).isEqualTo("thing4");
        assertThat(time.getValue()).isNotBlank();

        // 扣的是收件人自己的额度
        verify(userPushQuotaMapper).decrement(SUPERVISED_ID, PushTemplate.DAILY.getKey());
    }

    @Test
    @DisplayName("接收方没有 openid：不发送")
    void pushSkippedWithoutOpenid() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey())).thenReturn(1);
        when(sysUserMapper.selectById(SUPERVISOR_ID)).thenReturn(user(SUPERVISOR_ID, "小明", ""));

        notifyService.push(raised());

        verify(wxMaMsgService, never()).sendSubscribeMsg(any(WxMaSubscribeMessage.class));
        verify(eventMapper, never()).markPushed(any());
        assertThat(capturedLog().getResult()).isEqualTo(PushResult.SKIPPED_NO_OPENID);
    }

    @Test
    @DisplayName("推送日志写失败：不影响已经成功的推送")
    void pushLogFailureDoesNotBreakPush() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey())).thenReturn(1);
        doThrow(new RuntimeException("db down")).when(pushLogMapper).insert(any(PushLog.class));

        notifyService.push(raised());

        verify(wxMaMsgService).sendSubscribeMsg(any(WxMaSubscribeMessage.class));
        verify(eventMapper).markPushed(EVENT_ID);
    }

    @Test
    @DisplayName("模板：昵称与标题都截断到 20 字，心得不进模板")
    void templateFieldsAreTruncated() throws WxErrorException {
        when(userPushQuotaMapper.decrement(SUPERVISOR_ID, PushTemplate.DAILY.getKey())).thenReturn(1);
        when(sysUserMapper.selectById(SUPERVISED_ID))
                .thenReturn(user(SUPERVISED_ID, "很长的昵称很长的昵称很长的昵称很长的昵称很长的昵称", "o-sender"));
        when(goalMapper.selectById(GOAL_ID)).thenReturn(goal("很长的目标标题很长的目标标题很长的目标标题"));

        notifyService.push(raised());

        ArgumentCaptor<WxMaSubscribeMessage> captor = ArgumentCaptor.forClass(WxMaSubscribeMessage.class);
        verify(wxMaMsgService).sendSubscribeMsg(captor.capture());
        WxMaSubscribeMessage message = captor.getValue();

        assertThat(message.getToUser()).isEqualTo("o-receiver");
        assertThat(message.getTemplateId()).isEqualTo("template-1");
        assertThat(message.getPage()).isEqualTo("pages/event/event?eventId=300");
        assertThat(message.getData()).hasSize(4);
        // 顺序：昵称(thing2) → 目标(thing1) → 时间(thing4) → 状态(phrase3)
        assertThat(message.getData().get(0).getName()).isEqualTo("thing2");
        assertThat(message.getData().get(0).getValue().codePointCount(0, message.getData().get(0).getValue().length()))
                .isEqualTo(20);
        assertThat(message.getData().get(1).getName()).isEqualTo("thing1");
        assertThat(message.getData().get(1).getValue().codePointCount(0, message.getData().get(1).getValue().length()))
                .isEqualTo(20);
        assertThat(message.getData().get(3).getName()).isEqualTo("phrase3");
        assertThat(message.getData().get(3).getValue()).isEqualTo("已完成");
        // 打卡心得不进模板
        assertThat(message.toJson()).doesNotContain("心得");
    }

    private EventRaised raised() {
        return new EventRaised(EVENT_ID, SUPERVISED_ID, SUPERVISOR_ID, SUPERVISOR_ID,
                EventType.COMPLETED, GOAL_ID, PushTemplate.DAILY);
    }

    private PushLog capturedLog() {
        ArgumentCaptor<PushLog> captor = ArgumentCaptor.forClass(PushLog.class);
        verify(pushLogMapper).insert(captor.capture());
        return captor.getValue();
    }

    private SysUser user(Long id, String nickname, String openid) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setNickname(nickname);
        user.setOpenid(openid);
        user.setAvatarUrl("");
        return user;
    }

    private Goal goal(String title) {
        Goal goal = new Goal();
        goal.setId(GOAL_ID);
        goal.setSupervisedId(SUPERVISED_ID);
        goal.setSupervisorId(SUPERVISOR_ID);
        goal.setTitle(title);
        return goal;
    }
}
