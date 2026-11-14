package com.duotodo.domain;

import java.time.LocalDate;

/**
 * 到期日规则。
 *
 * <p>下一条目标的到期日 = {@code max(当前目标到期日 + 1 天, 今天)}。
 *
 * <p>规则**只在这里**实现 —— 散落复刻是到期日算错的根源。
 */
public final class DueDatePolicy {

    private DueDatePolicy() {
    }

    /**
     * 算出下一个目标的到期日。
     *
     * <p>两个边界：
     * <ul>
     *   <li>按时打卡 → 当前到期日 + 1 天，链是"承诺日历"，不随打卡时刻漂移</li>
     *   <li>补打（目标已过期）→ 取今天，不能定到已经过去的日期</li>
     * </ul>
     */
    public static LocalDate nextDueDate(LocalDate currentDueDate, LocalDate today) {
        LocalDate next = currentDueDate.plusDays(1);
        return next.isBefore(today) ? today : next;
    }
}
