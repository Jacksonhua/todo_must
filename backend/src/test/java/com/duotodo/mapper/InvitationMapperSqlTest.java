package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 邀请码的自定义 SQL。 */
class InvitationMapperSqlTest extends AbstractMapperSqlTest {

    @Test
    @DisplayName("占用邀请码：只有第一次成功（WHERE used_by IS NULL）")
    void markUsedOnlyOnce() {
        long supervisedId = user("小A");
        long firstSupervisor = user("小B");
        long secondSupervisor = user("小C");
        jdbc.update("INSERT INTO `invitation` (`code`, `supervised_id`, `goal_title`, `expires_at`) "
                        + "VALUES (?, ?, ?, ?)",
                "ABC123", supervisedId, "背单词", Timestamp.valueOf("2026-11-20 00:00:00"));

        assertThat(invitationMapper.markUsed("ABC123", firstSupervisor)).isEqualTo(1);
        // 已经被抢走：后到的不能再改 used_by
        assertThat(invitationMapper.markUsed("ABC123", secondSupervisor)).isZero();

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT `used_by`, `used_at` FROM `invitation` WHERE `code` = ?", "ABC123");
        assertThat(((Number) row.get("used_by")).longValue()).isEqualTo(firstSupervisor);
        assertThat(row.get("used_at")).isNotNull();
    }
}
