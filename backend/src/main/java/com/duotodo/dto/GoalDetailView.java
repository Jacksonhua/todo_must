package com.duotodo.dto;

import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalStatus;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 一条目标的详情 —— 首页点卡片进来的那个页面。
 *
 * <p>按 {@code goalId} 取，而不是"取当前目标"：当前目标本来就是个 id，
 * 以后日历想复用同一个页面时不用重写接口。
 *
 * @param id            目标 id
 * @param supervisedId  被监督者（清单的写入方）
 * @param supervisorId  监督者
 * @param title         目标内容
 * @param dueDate       到期日（计划日；日历按它聚合）
 * @param status        状态
 * @param completedAt   实际完成时刻（可能晚于 dueDate —— 补打）；未完成时为 null
 * @param canCheckIn    当前用户现在能不能打卡（本人 + 进行中 + 已到期）
 * @param canEditItems  当前用户能不能改清单（本人 + 进行中）
 * @param canTickItems  当前用户能不能勾选（在 canEditItems 基础上还要"已到期"）
 * @param items         清单，按 sort_order
 * @param itemTotal     清单项数
 * @param itemDone      已完成项数
 */
public record GoalDetailView(Long id, Long supervisedId, Long supervisorId, String title,
                              LocalDate dueDate, GoalStatus status, LocalDateTime completedAt,
                              boolean canCheckIn, boolean canEditItems, boolean canTickItems,
                              List<GoalItemView> items, int itemTotal, int itemDone,
                              Integer consecutivePostpones) {

    /**
     * @param viewerId      看这条目标的用户
     * @param items         清单
     * @param checkable     已到期且还没完成（只跟目标状态有关，跟人无关）
     */
    public static GoalDetailView of(Goal goal, Long viewerId, List<GoalItemView> items,
                                     boolean checkable, Integer consecutivePostpones) {
        boolean owner = goal.getSupervisedId().equals(viewerId);
        boolean active = goal.getStatus() == GoalStatus.ACTIVE;
        int done = (int) items.stream().filter(GoalItemView::done).count();
        return new GoalDetailView(
                goal.getId(),
                goal.getSupervisedId(),
                goal.getSupervisorId(),
                goal.getTitle(),
                goal.getDueDate(),
                goal.getStatus(),
                goal.getCompletedAt(),
                owner && active && checkable,
                owner && active,
                owner && active && checkable,
                items,
                items.size(),
                done,
                consecutivePostpones == null ? 0 : consecutivePostpones);
    }
}
