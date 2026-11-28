package com.duotodo.domain;

import com.duotodo.common.PushTemplate;
import com.duotodo.entity.EventType;

/**
 * 抛给推送层的一个事件：这件事已经写进库里了，去告诉该知道的人。
 *
 * <p>是在**事务提交之后**由 {@code EventPushListener} 消费的 —— 推送必须发生在事务提交之后，
 * 否则会出现"微信已经收到通知、数据库却回滚了"。
 *
 * @param eventId      事件 id
 * @param supervisedId 事件主体：被监督者
 * @param supervisorId 事件指向：监督者
 * @param receiverId   这条推送的收件人。可以是监督者，也可以是被监督者自己（21:00 提醒）
 * @param type         事件类型
 * @param goalId       关联的目标 id
 * @param template     用哪个微信模板推 —— 它决定扣谁的、扣哪个额度池
 */
public record EventRaised(Long eventId, Long supervisedId, Long supervisorId, Long receiverId,
                          EventType type, Long goalId, PushTemplate template) {
}
