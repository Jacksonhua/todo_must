package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 收件箱 / 「对方回应」/ 已读 的自定义 SQL。 */
class EventMapperSqlTest extends AbstractMapperSqlTest {

    @Test
    @DisplayName("未读数：只算 read_at IS NULL 的")
    void countUnreadOnlyCountsUnread() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        long first = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", null);
        event(supervisedId, supervisorId, EventType.NOT_COMPLETED.getCode(), goalId, null,
                "2026-11-14 21:00:00", null);
        jdbc.update("UPDATE `event` SET `read_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-14 10:05:00"), first);

        assertThat(eventMapper.countUnread(supervisorId, supervisedId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("确认：第一次抢到返回 1，第二次返回 0（幂等）")
    void confirmIfNotConfirmedIsIdempotent() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");
        long eventId = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", null);

        LocalDateTime now = LocalDateTime.of(2026, 11, 14, 11, 0);
        assertThat(eventMapper.confirmIfNotConfirmed(eventId, now, supervisorId)).isEqualTo(1);
        assertThat(eventMapper.confirmIfNotConfirmed(eventId, now.plusHours(1), supervisorId)).isZero();

        assertThat(eventMapper.selectById(eventId).getConfirmedAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("对方回应：只返回被确认/被评论过的事件，按最近一次回应倒序")
    void selectFeedbackOrdersByLatestResponse() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        // e1: 10:00 的事件，11:00 被确认
        long e1 = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", "2026-11-14 11:00:00");
        // e2: 09:00 的事件，12:00 才被评论 —— 虽然事件更早，但回应更晚，要排最前
        long e2 = event(supervisedId, supervisorId, EventType.NOT_COMPLETED.getCode(), goalId, null,
                "2026-11-14 09:00:00", null);
        comment(e2, supervisorId, "加油", "2026-11-14 12:00:00");
        // e3: 没被确认也没被评论 —— 不该出现
        event(supervisedId, supervisorId, EventType.POSTPONED.getCode(), goalId, null,
                "2026-11-14 08:00:00", null);

        // e1 已经被读过
        jdbc.update("UPDATE `event` SET `counterpart_read_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-14 11:05:00"), e1);

        List<Event> feedback = eventMapper.selectFeedback(supervisedId, 50);

        assertThat(feedback).extracting(Event::getId).containsExactly(e2, e1);
        assertThat(feedback.get(0).getCounterpartReadAt()).isNull();
        assertThat(feedback.get(1).getCounterpartReadAt())
                .isEqualTo(LocalDateTime.of(2026, 11, 14, 11, 5));
    }

    @Test
    @DisplayName("对方回应：limit 生效")
    void selectFeedbackRespectsLimit() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", "2026-11-14 11:00:00");

        assertThat(eventMapper.selectFeedback(supervisedId, 0)).isEmpty();
        assertThat(eventMapper.selectFeedback(supervisedId, 1)).hasSize(1);
    }

    @Test
    @DisplayName("重置「对方回应」已读：有新的评论/确认时重新变未读")
    void resetCounterpartReadSetsNull() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");
        long eventId = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", "2026-11-14 11:00:00");
        jdbc.update("UPDATE `event` SET `counterpart_read_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-14 11:05:00"), eventId);

        assertThat(eventMapper.resetCounterpartRead(eventId)).isEqualTo(1);
        assertThat(eventMapper.selectById(eventId).getCounterpartReadAt()).isNull();
    }

    @Test
    @DisplayName("补打卡：只把未确认的未完成事件标已读，已确认的不动")
    void markMissedReadOnlyWhenUnconfirmed() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long first = goal(supervisedId, supervisorId, "背单词", "2026-11-14");
        long firstEvent = event(supervisedId, supervisorId, EventType.NOT_COMPLETED.getCode(),
                first, null, "2026-11-14 21:00:00", null);
        long second = goal(supervisedId, supervisorId, "跑步", "2026-11-14");
        long secondEvent = event(supervisedId, supervisorId, EventType.NOT_COMPLETED.getCode(),
                second, null, "2026-11-14 21:00:00", "2026-11-14 21:30:00");

        LocalDateTime readAt = LocalDateTime.of(2026, 11, 14, 22, 10);

        assertThat(eventMapper.markMissedReadIfUnconfirmed(
                first, EventType.NOT_COMPLETED.getCode(), readAt)).isEqualTo(1);
        assertThat(eventMapper.selectById(firstEvent).getReadAt()).isEqualTo(readAt);

        // 已确认过的那条不动
        assertThat(eventMapper.markMissedReadIfUnconfirmed(
                second, EventType.NOT_COMPLETED.getCode(), readAt)).isZero();
        assertThat(eventMapper.selectById(secondEvent).getReadAt()).isNull();
    }

    @Test
    @DisplayName("角标待处理：只算未确认的完成/未完成，结案和改期不算")
    void countPendingOnlyActionable() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);

        long first = goal(supervisedId, supervisorId, "完成", "2026-11-14");
        event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), first, null,
                "2026-11-14 10:00:00", null);
        long second = goal(supervisedId, supervisorId, "未完成", "2026-11-14");
        event(supervisedId, supervisorId, EventType.NOT_COMPLETED.getCode(), second, null,
                "2026-11-14 21:00:00", null);
        long confirmed = goal(supervisedId, supervisorId, "已确认", "2026-11-14");
        event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), confirmed, null,
                "2026-11-13 10:00:00", "2026-11-13 11:00:00");
        long madeUp = goal(supervisedId, supervisorId, "补上了", "2026-11-14");
        jdbc.update("UPDATE `goal` SET `completed_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-14 22:10:00"), madeUp);
        event(supervisedId, supervisorId, EventType.NOT_COMPLETED.getCode(), madeUp, null,
                "2026-11-14 21:00:00", null);
        long postponed = goal(supervisedId, supervisorId, "改期", "2026-11-14");
        event(supervisedId, supervisorId, EventType.POSTPONED.getCode(), postponed, null,
                "2026-11-14 12:00:00", null);

        // 完成 + 未完成 + 改期（改期现在也是待处理）；已确认 / 已补上的不算
        assertThat(eventMapper.countPending(supervisorId,
                EventType.COMPLETED.getCode(), EventType.NOT_COMPLETED.getCode(),
                EventType.POSTPONED.getCode())).isEqualTo(3);
    }

    @Test
    @DisplayName("角标对方回应：确认过或有评论、且被监督者还没读的才计数")
    void countFeedbackUnreadOnlyUnreadResponses() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);

        long first = goal(supervisedId, supervisorId, "A", "2026-11-14");
        event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), first, null,
                "2026-11-14 10:00:00", "2026-11-14 11:00:00");
        long second = goal(supervisedId, supervisorId, "B", "2026-11-14");
        long commented = event(supervisedId, supervisorId, EventType.NOT_COMPLETED.getCode(), second, null,
                "2026-11-14 21:00:00", null);
        comment(commented, supervisorId, "加油", "2026-11-14 21:10:00");
        long third = goal(supervisedId, supervisorId, "C", "2026-11-14");
        long read = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), third, null,
                "2026-11-13 10:00:00", "2026-11-13 11:00:00");
        jdbc.update("UPDATE `event` SET `counterpart_read_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-13 11:05:00"), read);
        long fourth = goal(supervisedId, supervisorId, "D", "2026-11-14");
        event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), fourth, null,
                "2026-11-12 10:00:00", null);

        assertThat(eventMapper.countFeedbackUnread(supervisedId)).isEqualTo(2);
    }

    @Test
    @DisplayName("同一目标同一类型，两个收件人各一行：唯一键含 receiver_id")
    void sameTypeCoexistsForTwoReceivers() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        // 21:00 的「未完成」：监督者一行、被监督者一行
        long forSupervisor = event(supervisedId, supervisorId, supervisorId,
                EventType.NOT_COMPLETED.getCode(), goalId, null, "2026-11-14 21:00:00", null);
        long forSupervised = event(supervisedId, supervisorId, supervisedId,
                EventType.NOT_COMPLETED.getCode(), goalId, null, "2026-11-14 21:00:00", null);

        assertThat(forSupervisor).isNotEqualTo(forSupervised);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM `event` WHERE `goal_id` = ?",
                Integer.class, goalId)).isEqualTo(2);
    }

    @Test
    @DisplayName("未读数按收件人算：发给被监督者的提醒不算监督者的未读")
    void countUnreadIsPerReceiver() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        event(supervisedId, supervisorId, supervisorId,
                EventType.COMPLETED.getCode(), goalId, null, "2026-11-14 10:00:00", null);
        event(supervisedId, supervisorId, supervisedId,
                EventType.NOT_COMPLETED.getCode(), goalId, null, "2026-11-14 21:00:00", null);

        assertThat(eventMapper.countUnread(supervisorId, supervisedId)).isEqualTo(1L);
        assertThat(eventMapper.countUnread(supervisedId, supervisedId)).isEqualTo(1L);
    }

    @Test
    @DisplayName("确认只认收件人：监督者确认不了发给被监督者的那条")
    void confirmRequiresMatchingReceiver() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");
        long reminder = event(supervisedId, supervisorId, supervisedId,
                EventType.NOT_COMPLETED.getCode(), goalId, null, "2026-11-14 21:00:00", null);

        LocalDateTime now = LocalDateTime.of(2026, 11, 14, 22, 0);

        // 收件人是被监督者，却拿监督者的 id 去确认 —— 必须打不中
        assertThat(eventMapper.confirmIfNotConfirmed(reminder, now, supervisorId)).isZero();
        assertThat(eventMapper.confirmIfNotConfirmed(reminder, now, supervisedId)).isEqualTo(1);
    }

    @Test
    @DisplayName("角标只数收件人=我且监督者=我：被监督者那条提醒不算待处理")
    void countPendingExcludesSupervisedReminder() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        event(supervisedId, supervisorId, supervisorId,
                EventType.NOT_COMPLETED.getCode(), goalId, null, "2026-11-14 21:00:00", null);
        event(supervisedId, supervisorId, supervisedId,
                EventType.NOT_COMPLETED.getCode(), goalId, null, "2026-11-14 21:00:00", null);

        assertThat(eventMapper.countPending(supervisorId,
                EventType.COMPLETED.getCode(), EventType.NOT_COMPLETED.getCode(),
                EventType.POSTPONED.getCode())).isEqualTo(1);
        // 被监督者自己没有「等我处理」的东西（他的角标走「对方回应」）
        assertThat(eventMapper.countPending(supervisedId,
                EventType.COMPLETED.getCode(), EventType.NOT_COMPLETED.getCode(),
                EventType.POSTPONED.getCode())).isZero();
    }

    @Test
    @DisplayName("「已接受」事件：收件人写成被监督者，类型映射正确")
    void invitationAcceptedEventRoundTrip() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        long id = event(supervisedId, supervisorId, supervisedId,
                EventType.INVITATION_ACCEPTED.getCode(), goalId, null, "2026-11-14 10:00:00", null);

        Event loaded = eventMapper.selectById(id);
        assertThat(loaded.getType()).isEqualTo(EventType.INVITATION_ACCEPTED);
        assertThat(loaded.getReceiverId()).isEqualTo(supervisedId);
        // 纯告知：没有可确认的东西
        assertThat(loaded.getConfirmedAt()).isNull();
    }

    @Test
    @DisplayName("标记已推送：pushed 从 0 变 1")
    void markPushed() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");
        long eventId = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", null);

        assertThat(eventMapper.markPushed(eventId)).isEqualTo(1);
        assertThat(eventMapper.selectById(eventId).getPushed()).isTrue();
    }
}
