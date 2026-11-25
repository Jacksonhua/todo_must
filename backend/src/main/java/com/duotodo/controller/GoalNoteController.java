package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.CreateGoalNoteRequest;
import com.duotodo.dto.GoalNoteView;
import com.duotodo.security.LoginUser;
import com.duotodo.service.GoalNoteService;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 目标留言。双方都能写，**没有业务后果**（不加额度、不改确认、不推送）。
 *
 * <p>跟 {@code /events/{id}/interactions} 是两回事：那个是"评论 + 确认授权"，
 * 会让额度 +1。这里纯粹是说话。
 */
@RestController
@RequestMapping("/api/v1/goals")
@RequiredArgsConstructor
public class GoalNoteController {

    private final GoalNoteService goalNoteService;

    @GetMapping("/{goalId}/notes")
    public R<List<GoalNoteView>> list(@PathVariable Long goalId,
                                      @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalNoteService.list(user.userId(), goalId));
    }

    @PostMapping("/{goalId}/notes")
    public R<GoalNoteView> create(@PathVariable Long goalId,
                                  @Valid @RequestBody CreateGoalNoteRequest request,
                                  @AuthenticationPrincipal LoginUser user) {
        return R.ok(goalNoteService.create(user.userId(), goalId, request.content()));
    }

    /**
     * 标记已读：打开详情页时调，把"别人写给我、还没读"的留言全部标掉。
     */
    @PostMapping("/{goalId}/notes/read")
    public R<Void> markRead(@PathVariable Long goalId,
                            @AuthenticationPrincipal LoginUser user) {
        goalNoteService.markRead(user.userId(), goalId);
        return R.ok(null);
    }
}
