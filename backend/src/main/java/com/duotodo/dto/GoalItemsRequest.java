package com.duotodo.dto;

import com.duotodo.common.Constraints;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * 整份清单的输入：编辑时**整体提交**，服务端按 id 对账（改 / 增 / 删）。
 *
 * <p>为什么是整体替换而不是逐项接口：一份清单最多 5 项，一次提交能保证
 * 「顺序 + 增删」是一个原子动作，不会出现"改到一半"的中间态。
 *
 * @param items 0~5 项；空列表表示清空清单
 */
public record GoalItemsRequest(
        @NotNull(message = "items 不能为空")
        @Size(max = Constraints.MAX_GOAL_ITEMS, message = "最多 5 项子任务")
        List<@Valid GoalItemRequest> items) {
}
