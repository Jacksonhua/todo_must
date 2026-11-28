package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.CompleteGoalRequest;
import com.duotodo.dto.CompleteGoalView;
import com.duotodo.dto.GoalDetailView;
import com.duotodo.dto.GoalItemsRequest;
import com.duotodo.dto.GoalItemView;
import com.duotodo.dto.GoalTitleRequest;
import com.duotodo.dto.GoalView;
import com.duotodo.dto.ItemDoneRequest;
import com.duotodo.dto.PostponeGoalRequest;
import com.duotodo.security.LoginUser;
import com.duotodo.service.GoalItemService;
import com.duotodo.service.GoalService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 目标接口。
 */
@RestController
@RequestMapping("/api/v1/goals")
@RequiredArgsConstructor
public class GoalController {

    private final GoalService goalService;
    private final GoalItemService goalItemService;

    /**
     * 打卡：完成当前目标 + 同时接上下一个目标。
     *
     * <p>{@code nextTitle} 必填 —— 链不可断，提交时若为空返回 42201。
     */
    @PostMapping("/{goalId}/complete")
    public R<CompleteGoalView> complete(@PathVariable Long goalId,
                                        @Valid @RequestBody CompleteGoalRequest request,
                                        @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalService.complete(user.userId(), goalId, request.note(), request.nextTitle(),
                Boolean.TRUE.equals(request.grantedDaily())));
    }

    /**
     * 改期：声明当前目标不作数，指定新的到期日。
     *
     * <p>产生一条「改期」事件，**只在站内**，不推送、不消耗额度。
     */
    @PostMapping("/{goalId}/postpone")
    public R<GoalView> postpone(@PathVariable Long goalId,
                                 @Valid @RequestBody PostponeGoalRequest request,
                                 @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalService.postpone(user.userId(), goalId, request.newDueDate(), request.title()));
    }

    /**
     * 改当前目标的标题。
     *
     * <p>打卡后当前目标就是「明天那一条」，用户常常想顺手改个措辞。
     * 只改标题：不动到期日、不产生事件、不推送。
     */
    @PostMapping("/{goalId}/title")
    public R<GoalView> rename(@PathVariable Long goalId,
                              @Valid @RequestBody GoalTitleRequest request,
                              @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalService.renameGoal(user.userId(), goalId, request.title()));
    }

    /**
     * 目标详情：标题 + 清单 + 「我能做什么」。段内双方都能看。
     */
    @GetMapping("/{goalId}")
    public R<GoalDetailView> detail(@PathVariable Long goalId,
                                    @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalService.detail(user.userId(), goalId));
    }

    /**
     * 整份提交清单（0~5 项）。只有目标的归属人能改；编辑不受日期限制。
     */
    @PutMapping("/{goalId}/items")
    public R<List<GoalItemView>> replaceItems(@PathVariable Long goalId,
                                              @Valid @RequestBody GoalItemsRequest request,
                                              @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalItemService.replace(user.userId(), goalId, request.items()));
    }

    /**
     * 勾选 / 取消勾选一项。
     *
     * <p>只有归属人能勾，且只能勾**已到期**的目标 —— 和打卡同一条线（T-035）。
     */
    @PatchMapping("/{goalId}/items/{itemId}")
    public R<GoalItemView> setItemDone(@PathVariable Long goalId, @PathVariable Long itemId,
                                       @RequestBody ItemDoneRequest request,
                                       @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalItemService.setDone(user.userId(), goalId, itemId, request.done()));
    }
}
