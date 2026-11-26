package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.GoalTitleRequest;
import com.duotodo.dto.GoalView;
import com.duotodo.security.LoginUser;
import com.duotodo.service.GoalService;
import com.duotodo.service.RelationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 关系接口。
 *
 * <p>关系用**有序对** {@code (被监督者, 监督者)} 定位 —— 一个人可以同时被多个人监督，
 * 只给一个 id 会产生歧义。
 */
@RestController
@RequestMapping("/api/v1/relations")
@RequiredArgsConstructor
@Validated
public class RelationController {

    private final RelationService relationService;
    private final GoalService goalService;

    /**
     * 解散关系 / 停止监督。任一方都可以调用。
     */
    @DeleteMapping("/{supervisedId}/{supervisorId}")
    public R<Void> dissolve(@PathVariable Long supervisedId, @PathVariable Long supervisorId,
                            @AuthenticationPrincipal LoginUser user) {
        relationService.dissolve(user.userId(), supervisedId, supervisorId);
        return R.ok();
    }

    /**
     * 这条关系当前的进行中目标。链断过时返回 {@code null}。
     */
    @GetMapping("/{supervisedId}/{supervisorId}/current")
    public R<GoalView> current(@PathVariable Long supervisedId, @PathVariable Long supervisorId,
                               @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalService.currentGoal(user.userId(), supervisedId, supervisorId));
    }

    /**
     * 补建一个目标 —— 只在这条链没有进行中的目标时可用。
     */
    @PostMapping("/{supervisedId}/{supervisorId}/goals")
    public R<GoalView> createGoal(@PathVariable Long supervisedId, @PathVariable Long supervisorId,
                                  @Valid @RequestBody GoalTitleRequest request,
                                  @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalService.createGoal(user.userId(), supervisedId, supervisorId, request.title()));
    }
}
