package com.duotodo.service;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.bean.WxMaSubscribeMessage;
import com.duotodo.common.AppProperties;
import com.duotodo.common.Texts;
import com.duotodo.domain.EventRaised;
import com.duotodo.entity.Goal;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.SysUserMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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

    private final RelationMapper relationMapper;
    private final EventMapper eventMapper;
    private final SysUserMapper sysUserMapper;
    private final GoalMapper goalMapper;
    private final WxMaService wxMaService;
    private final AppProperties appProperties;
    private final Clock clock;

    /**
     * 尝试把事件推给对方。
     */
    public void push(EventRaised raised) {
        // 额度扣减用带条件的原子更新：扣到才推，扣不到就说明额度用完了
        int deducted = relationMapper.decrementQuota(raised.supervisedId(), raised.supervisorId());
        if (deducted == 0) {
            log.info("额度不足，事件留在站内 eventId={}", raised.eventId());
            return;
        }

        if (send(raised)) {
            eventMapper.markPushed(raised.eventId());
        }
    }

    /**
     * 组装模板并发送。返回是否真的发出去。
     */
    private boolean send(EventRaised raised) {
        SysUser receiver = sysUserMapper.selectById(raised.supervisorId());
        if (receiver == null || receiver.getOpenid() == null || receiver.getOpenid().isBlank()) {
            log.warn("接收方没有 openid，放弃推送 eventId={}", raised.eventId());
            return false;
        }
        SysUser sender = sysUserMapper.selectById(raised.supervisedId());
        Goal goal = goalMapper.selectById(raised.goalId());

        AppProperties.Subscribe config = appProperties.getWechat().getSubscribe();
        int maxLength = config.getMaxFieldLength();

        try {
            WxMaSubscribeMessage message = WxMaSubscribeMessage.builder()
                    .toUser(receiver.getOpenid())
                    .templateId(config.getTemplateId())
                    .page(config.getPage().replace("{eventId}", String.valueOf(raised.eventId())))
                    .build();

            // 昵称与标题都要按模板字段的长度上限截断 —— 超了微信返回 47003，推送直接废掉
            message.addData(new WxMaSubscribeMessage.MsgData()
                    .setName(config.getFieldName())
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
            log.info("订阅消息推送成功 eventId={} receiver={}", raised.eventId(), raised.supervisorId());
            return true;
        } catch (WxErrorException ex) {
            log.warn("订阅消息推送失败 eventId={} errCode={}", raised.eventId(), ex.getError().getErrorCode());
            return false;
        }
    }
}
