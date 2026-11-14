package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.CompleteGoalRequest;
import com.duotodo.dto.CompleteGoalView;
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
}
