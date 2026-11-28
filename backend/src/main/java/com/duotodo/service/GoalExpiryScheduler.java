package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.PushTemplate;
import com.duotodo.domain.EventRaised;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 到期检查。
 *
 * <p>到期日当天 21:00，还没完成的目标产生「未完成」事件 → **两个人各一条**：
 * 监督者一条（去催/去评论），被监督者自己一条（该动手的是他）。
 * "你没完成"是这个产品**存在的理由**。
 *
 * <p>**幂等**：同一个目标、同一个收件人最多产生一条「未完成」事件，
 * 靠 {@code event.uk_goal_type_receiver} 兜底。任务重复执行、多实例部署都不会重复发事件。
 *
 * <p>**不加事务**：一条一条处理，每条自己提交。理由是
 * {@code INSERT ... ON DUPLICATE KEY UPDATE} 的 affected rows 在 Connector/J 下
 * 语义不确定（{@code useAffectedRows} 默认值会改变返回值），
 * 而直接捕获唯一键冲突是确定可靠的。顺带，单条失败不会拖垮整批。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoalExpiryScheduler {

    private final GoalMapper goalMapper;
    private final EventMapper eventMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /**
     * 扫描到期日=今天、且还在进行中的目标。
     */
    @Scheduled(cron = "${app.schedule.expiry-cron}")
    public void markMissedGoals() {
        LocalDate today = LocalDate.now(clock);
        List<Goal> overdue = goalMapper.selectList(Wrappers.<Goal>lambdaQuery()
                .eq(Goal::getStatus, GoalStatus.ACTIVE)
                .eq(Goal::getDueDate, today));
        if (overdue.isEmpty()) {
            log.debug("今天没有到期未完成的目标");
            return;
        }
        for (Goal goal : overdue) {
            // 两个收件人：监督者 + 被监督者自己。必须**按行**兜异常 ——
            // 监督者那行撞了唯一键，不能把被监督者那行一起跳过。
            raiseIfAbsent(goal, goal.getSupervisorId());
            raiseIfAbsent(goal, goal.getSupervisedId());
        }
    }

    /**
     * 给一个收件人写「未完成」。已经写过就跳过。
     */
    private void raiseIfAbsent(Goal goal, Long receiverId) {
        try {
            raiseMissedEvent(goal, receiverId);
        } catch (DuplicateKeyException ex) {
            // 这个收件人那一行已经生成过了（任务重复执行 / 多实例）
            log.debug("「未完成」事件已存在 goalId={} receiver={}", goal.getId(), receiverId);
        } catch (RuntimeException ex) {
            // 一条出问题不能拖垮整批
            log.error("生成「未完成」事件失败 goalId={} receiver={}", goal.getId(), receiverId, ex);
        }
    }

    private void raiseMissedEvent(Goal goal, Long receiverId) {
        Event event = new Event();
        event.setRelationId(goal.getRelationId());
        event.setSupervisedId(goal.getSupervisedId());
        event.setSupervisorId(goal.getSupervisorId());
        event.setReceiverId(receiverId);
        event.setType(EventType.NOT_COMPLETED);
        event.setGoalId(goal.getId());
        event.setPushed(false);
        eventMapper.insert(event);

        // 发布 → 事务提交后推送。这里没有事务，监听器的 fallbackExecution 会立即执行
        eventPublisher.publishEvent(new EventRaised(event.getId(), goal.getSupervisedId(),
                goal.getSupervisorId(), receiverId, EventType.NOT_COMPLETED, goal.getId(),
                PushTemplate.DAILY));
    }
}
