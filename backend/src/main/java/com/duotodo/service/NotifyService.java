package com.duotodo.service;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.bean.WxMaSubscribeMessage;
import com.duotodo.common.AppProperties;
import com.duotodo.common.PushTemplate;
import com.duotodo.common.Texts;
import com.duotodo.domain.EventRaised;
import com.duotodo.entity.Goal;
import com.duotodo.entity.PushLog;
import com.duotodo.entity.PushResult;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.PushLogMapper;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.chanjar.weixin.common.error.WxErrorException;
import org.springframework.stereotype.Service;

/**
 * 把事件推给对方。
 *
 * <p>**额度在尝试推送的那一刻扣，失败不回补**（见 ADR-0003）。
 * 这样服务端计数永远 ≤ 微信侧真实计数：
 * <ul>
 *   <li>计数偏高 → 每次推送都 43101，微信推送永久失效且无法自愈</li>
 *   <li>计数偏低 → 偶尔少推一条，降级站内，可接受</li>
 * </ul>
 * 所以宁可少推，不可多算。
 *
 * <p>推不出去就**不重试、不补偿、不提醒用户** —— 事件留在站内，等人来看。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotifyService {

    private final UserPushQuotaMapper userPushQuotaMapper;
    private final EventMapper eventMapper;
    private final SysUserMapper sysUserMapper;
    private final GoalMapper goalMapper;
    private final PushLogMapper pushLogMapper;
    private final WxMaService wxMaService;
    private final AppProperties appProperties;
    private final Clock clock;

    /**
     * 尝试把事件推给收件人。
     */
    public void push(EventRaised raised) {
        // 额度扣减用带条件的原子更新：扣到才推，扣不到就说明额度用完了。
        // 扣的是**收件人自己**的、**这个模板**的额度池 —— 断卡额度不会被日常推送吃掉。
        int deducted = userPushQuotaMapper.decrement(raised.receiverId(), raised.template().getKey());
        if (deducted == 0) {
            log.info("额度不足，事件留在站内 eventId={} receiver={} template={}",
                    raised.eventId(), raised.receiverId(), raised.template().getKey());
            writeLog(raised.eventId(), null, PushResult.SKIPPED_NO_QUOTA, null);
            return;
        }

        PushOutcome outcome = send(raised);
        if (outcome.result() == PushResult.SUCCESS) {
            eventMapper.markPushed(raised.eventId());
        }

        // 真正尝试过的才记模板 id；额度不足 / 没 openid 的跳过没有用模板
        boolean attempted = outcome.result() == PushResult.SUCCESS || outcome.result() == PushResult.FAILED;
        writeLog(raised.eventId(),
                attempted ? appProperties.getWechat().template(raised.template()).getTemplateId() : null,
                outcome.result(), outcome.errorCode());
    }

    /**
     * 组装模板并发送。
     */
    private PushOutcome send(EventRaised raised) {
        SysUser receiver = sysUserMapper.selectById(raised.receiverId());
        if (receiver == null || receiver.getOpenid() == null || receiver.getOpenid().isBlank()) {
            log.warn("接收方没有 openid，放弃推送 eventId={}", raised.eventId());
            return new PushOutcome(PushResult.SKIPPED_NO_OPENID, null);
        }
        // 模板里的「对方昵称」要相对收件人说：发给监督者的行，对方是被监督者；
        // 发给被监督者的提醒，对方是监督者
        Long senderId = Objects.equals(raised.receiverId(), raised.supervisorId())
                ? raised.supervisedId()
                : raised.supervisorId();
        SysUser sender = sysUserMapper.selectById(senderId);
        Goal goal = goalMapper.selectById(raised.goalId());

        AppProperties.Subscribe config = appProperties.getWechat().template(raised.template());
        int maxLength = config.getMaxFieldLength();

        try {
            WxMaSubscribeMessage message = WxMaSubscribeMessage.builder()
                    .toUser(receiver.getOpenid())
                    .templateId(config.getTemplateId())
                    .page(config.getPage().replace("{eventId}", String.valueOf(raised.eventId())))
                    .build();

            // 昵称与标题都要按模板字段的长度上限截断 —— 超了微信返回 47003，推送直接废掉
            message.addData(new WxMaSubscribeMessage.MsgData()
                    .setName(config.getFieldNickname())
                    .setValue(Texts.truncate(sender == null ? "" : sender.getNickname(), maxLength)));
            message.addData(new WxMaSubscribeMessage.MsgData()
                    .setName(config.getFieldGoal())
                    .setValue(Texts.truncate(goal == null ? "" : goal.getTitle(), maxLength)));
            message.addData(new WxMaSubscribeMessage.MsgData()
                    .setName(config.getFieldTime())
                    .setValue(LocalDateTime.now(clock).format(DateTimeFormatter.ofPattern(config.getTimeFormat()))));
            message.addData(new WxMaSubscribeMessage.MsgData()
                    .setName(config.getFieldStatus())
                    .setValue(raised.type().getLabel()));

            // 打卡心得【不】进模板：超长触发 47003、含敏感词触发 45168，都是用户内容，防不住
            wxMaService.getMsgService().sendSubscribeMsg(message);
            log.info("订阅消息推送成功 eventId={} receiver={} template={}",
                    raised.eventId(), raised.receiverId(), raised.template().getKey());
            return new PushOutcome(PushResult.SUCCESS, null);
        } catch (WxErrorException ex) {
            int errorCode = ex.getError().getErrorCode();
            log.warn("订阅消息推送失败 eventId={} errCode={}", raised.eventId(), errorCode);
            return new PushOutcome(PushResult.FAILED, errorCode);
        } catch (RuntimeException ex) {
            // 超时、SDK 内部错误、序列化失败：同样是「尝试过但没成功」，必须留一行 FAILED，
            // 否则额度扣了、审计是空的。
            //
            // 异常消息和堆栈不进 warn —— 微信 SDK 的异常可能带着请求体（含 openid），
            // 而 openid 不许进日志。详情降级到 debug。
            log.warn("订阅消息推送异常 eventId={} errorType={}",
                    raised.eventId(), ex.getClass().getSimpleName());
            log.debug("订阅消息推送异常详情 eventId={}", raised.eventId(), ex);
            // 没有微信错误码可记，留空而不是编一个本地码
            return new PushOutcome(PushResult.FAILED, null);
        }
    }

    /**
     * 写一条审计日志。
     *
     * <p>审计是**旁路**：写失败只 warn，不能反过来影响已经发生的推送 ——
     * 额度已经扣了、消息可能已经发出去了，这里再抛异常只会让调用方以为整次推送失败。
     */
    private void writeLog(Long eventId, String templateId, PushResult result, Integer errorCode) {
        try {
            PushLog entry = new PushLog();
            entry.setEventId(eventId);
            entry.setTemplateId(templateId);
            entry.setResult(result);
            entry.setErrorCode(errorCode);
            entry.setCreatedAt(LocalDateTime.now(clock));
            pushLogMapper.insert(entry);
        } catch (RuntimeException ex) {
            log.warn("推送日志写入失败 eventId={} result={}", eventId, result, ex);
        }
    }

    private record PushOutcome(PushResult result, Integer errorCode) {
    }
}
