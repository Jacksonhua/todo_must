package com.duotodo.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DueDatePolicyTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 14);

    @Test
    @DisplayName("按时打卡：下一条的到期日是当前到期日 + 1 天")
    void onTimeCheckIn() {
        LocalDate current = LocalDate.of(2026, 11, 14);

        assertThat(DueDatePolicy.nextDueDate(current, TODAY)).isEqualTo(LocalDate.of(2026, 11, 15));
    }

    @Test
    @DisplayName("当天晚上打卡：下一条仍然是明天，不是后天")
    void lateSameDayCheckIn() {
        LocalDate current = LocalDate.of(2026, 11, 14);

        assertThat(DueDatePolicy.nextDueDate(current, TODAY)).isEqualTo(LocalDate.of(2026, 11, 15));
    }

    @Test
    @DisplayName("补打过期目标：下一条定到今天，不能定到已经过去的日期")
    void overdueCheckInResetsToToday() {
        LocalDate current = LocalDate.of(2026, 11, 1);

        assertThat(DueDatePolicy.nextDueDate(current, TODAY)).isEqualTo(TODAY);
    }

    @Test
    @DisplayName("跨月：11 月 30 日打卡 → 12 月 1 日")
    void crossesMonthBoundary() {
        LocalDate current = LocalDate.of(2026, 11, 30);

        assertThat(DueDatePolicy.nextDueDate(current, TODAY)).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    @DisplayName("跨年：12 月 31 日打卡 → 次年 1 月 1 日")
    void crossesYearBoundary() {
        LocalDate current = LocalDate.of(2026, 12, 31);

        assertThat(DueDatePolicy.nextDueDate(current, TODAY)).isEqualTo(LocalDate.of(2027, 1, 1));
    }

    @Test
    @DisplayName("闰年：2 月 28 日打卡 → 2 月 29 日")
    void handlesLeapYear() {
        LocalDate current = LocalDate.of(2028, 2, 28);

        assertThat(DueDatePolicy.nextDueDate(current, TODAY)).isEqualTo(LocalDate.of(2028, 2, 29));
    }

    @Test
    @DisplayName("刚好等于今天：取今天 + 1，不取今天")
    void dueDateEqualsToday() {
        LocalDate current = LocalDate.of(2026, 11, 13);

        assertThat(DueDatePolicy.nextDueDate(current, TODAY)).isEqualTo(LocalDate.of(2026, 11, 14));
    }
}
