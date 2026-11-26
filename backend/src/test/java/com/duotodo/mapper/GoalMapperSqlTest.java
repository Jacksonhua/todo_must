package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.duotodo.dto.ItemProgress;
import com.duotodo.dto.UnreadNotes;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 清单 / 留言的自定义 SQL。
 *
 * <p>这里就是 {@code javaType="int"} 那个坑的守卫：查询真的返回一行时，
 * MyBatis 必须能实例化 {@link ItemProgress} / {@link UnreadNotes}。
 */
class GoalMapperSqlTest extends AbstractMapperSqlTest {

    @Test
    @DisplayName("清单进度：一条 SQL 算出 total/done，并映射成 record")
    void progressByGoalIdsMapsRecord() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        goalItem(goalId, "第 1 项", true, 0);
        goalItem(goalId, "第 2 项", false, 1);
        goalItem(goalId, "第 3 项", true, 2);

        List<ItemProgress> list = goalItemMapper.progressByGoalIds(List.of(goalId));

        assertThat(list).hasSize(1);
        assertThat(list.get(0).goalId()).isEqualTo(goalId);
        assertThat(list.get(0).total()).isEqualTo(3);
        assertThat(list.get(0).done()).isEqualTo(2);
    }

    @Test
    @DisplayName("清单进度：没有清单项的目标不出现（GROUP BY 自然过滤）")
    void progressSkipsGoalsWithoutItems() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        assertThat(goalItemMapper.progressByGoalIds(List.of(goalId))).isEmpty();
    }

    @Test
    @DisplayName("未读留言：只算「别人写的」且还没读的")
    void countUnreadByGoalIdsMapsRecord() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        // 被监督者写了两条、监督者自己写了一条；监督者视角看未读
        goalNote(goalId, supervisedId, "第一条", null);
        goalNote(goalId, supervisedId, "第二条", null);
        goalNote(goalId, supervisorId, "自己写的", null);

        List<UnreadNotes> list = goalNoteMapper.countUnreadByGoalIds(List.of(goalId), supervisorId);

        assertThat(list).hasSize(1);
        assertThat(list.get(0).goalId()).isEqualTo(goalId);
        assertThat(list.get(0).unread()).isEqualTo(2L);
    }

    @Test
    @DisplayName("标记留言已读：只标别人的、只标没读过的，重复调用不会重复计数")
    void markReadOnlyTouchesOthersUnread() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");

        goalNote(goalId, supervisedId, "第一条", null);
        goalNote(goalId, supervisedId, "第二条", "2026-11-14 12:00:00");
        goalNote(goalId, supervisorId, "自己写的", null);

        int updated = goalNoteMapper.markRead(goalId, supervisorId, LocalDateTime.of(2026, 11, 14, 13, 0));
        assertThat(updated).isEqualTo(1);

        // 已经读过的（第二条）和自己写的不算
        int again = goalNoteMapper.markRead(goalId, supervisorId, LocalDateTime.of(2026, 11, 14, 14, 0));
        assertThat(again).isZero();
    }

    @Test
    @DisplayName("最后一次打卡：跨同一条关系的多条目标取 MAX")
    void selectLastCompletedAtTakesMaxAcrossChain() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long first = goal(supervisedId, supervisorId, "背单词", "2026-11-12");
        long second = goal(supervisedId, supervisorId, "跑步", "2026-11-14");

        completion(first, "第一次", "2026-11-12 09:00:00");
        completion(second, "第二次", "2026-11-14 21:30:00");

        assertThat(completionMapper.selectLastCompletedAt(supervisedId, supervisorId))
                .isEqualTo(LocalDateTime.of(2026, 11, 14, 21, 30));
    }

    @Test
    @DisplayName("最后一次打卡：一条记录都没有时返回 null")
    void selectLastCompletedAtWithoutCompletions() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);

        assertThat(completionMapper.selectLastCompletedAt(supervisedId, supervisorId)).isNull();
    }
}
