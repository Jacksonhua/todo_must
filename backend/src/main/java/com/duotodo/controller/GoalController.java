package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.CompleteGoalRequest;
import com.duotodo.dto.CompleteGoalView;
import com.duotodo.dto.GoalTitleRequest;
import com.duotodo.dto.GoalView;
import com.duotodo.dto.PostponeGoalRequest;
import com.duotodo.security.LoginUser;
import com.duotodo.service.GoalService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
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

    /**
     * 打卡：完成当前目标 + 同时接上下一个目标。
     *
     * <p>{@code nextTitle} 必填 —— 链不可断，提交时若为空返回 42201。
     */
    @PostMapping("/{goalId}/complete")
    public R<CompleteGoalView> complete(@PathVariable Long goalId,
                                        @Valid @RequestBody CompleteGoalRequest request,
                                        @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalService.complete(user.userId(), goalId, request.note(), request.nextTitle()));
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
}
