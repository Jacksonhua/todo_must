package com.duotodo.service;

import com.duotodo.domain.EventRaised;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 事件推送的触发点。
 *
 * <p>{@code AFTER_COMMIT} —— 推送必须发生在**事务提交之后**：
 * 不能出现"微信已经收到通知，但事务回滚了，库里根本没有这条打卡"。
 *
 * <p>{@code fallbackExecution = true} —— 没有事务时立即执行（此时没有"未提交"这回事）。
 */
@Component
@RequiredArgsConstructor
public class EventPushListener {

    private final NotifyService notifyService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onEventRaised(EventRaised raised) {
        notifyService.push(raised);
    }
}
