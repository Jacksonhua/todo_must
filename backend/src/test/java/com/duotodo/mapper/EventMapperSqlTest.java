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
        assertThat(eventMapper.confirmIfNotConfirmed(eventId, now)).isEqualTo(1);
        assertThat(eventMapper.confirmIfNotConfirmed(eventId, now.plusHours(1))).isZero();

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
        jdbc.update("UPDATE `event` SET `supervised_read_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-14 11:05:00"), e1);

        List<Event> feedback = eventMapper.selectFeedback(supervisedId, 50);

        assertThat(feedback).extracting(Event::getId).containsExactly(e2, e1);
        assertThat(feedback.get(0).getSupervisedReadAt()).isNull();
        assertThat(feedback.get(1).getSupervisedReadAt())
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
    @DisplayName("重置被监督者已读：有新的评论/确认时重新变未读")
    void resetSupervisedReadSetsNull() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");
        long eventId = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", "2026-11-14 11:00:00");
        jdbc.update("UPDATE `event` SET `supervised_read_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-14 11:05:00"), eventId);

        assertThat(eventMapper.resetSupervisedRead(eventId)).isEqualTo(1);
        assertThat(eventMapper.selectById(eventId).getSupervisedReadAt()).isNull();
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

        assertThat(eventMapper.countPending(supervisorId,
                EventType.COMPLETED.getCode(), EventType.NOT_COMPLETED.getCode())).isEqualTo(2);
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
        jdbc.update("UPDATE `event` SET `supervised_read_at` = ? WHERE `id` = ?",
                java.sql.Timestamp.valueOf("2026-11-13 11:05:00"), read);
        long fourth = goal(supervisedId, supervisorId, "D", "2026-11-14");
        event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), fourth, null,
                "2026-11-12 10:00:00", null);

        assertThat(eventMapper.countFeedbackUnread(supervisedId)).isEqualTo(2);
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
