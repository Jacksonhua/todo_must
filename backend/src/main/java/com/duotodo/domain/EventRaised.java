package com.duotodo.domain;

import com.duotodo.entity.EventType;

/**
 * 领域事件：一条事件已经写进库，该推给对方了。
 *
 * <p>在事务里发布，由 {@code EventPushListener} 在**事务提交后**消费 ——
 * 推送必须发生在数据落库之后，不能出现"推了但事务回滚"。
 *
 * @param eventId      事件 id
 * @param supervisedId 事件主体：被监督者
 * @param supervisorId 事件接收者：监督者
 * @param type         事件类型
 * @param goalId       关联的目标 id
 */
public record EventRaised(Long eventId, Long supervisedId, Long supervisorId, EventType type, Long goalId) {
}
