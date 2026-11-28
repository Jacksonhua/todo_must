package com.duotodo.controller;

import com.duotodo.common.PageResult;
import com.duotodo.common.R;
import com.duotodo.dto.BadgeView;
import com.duotodo.dto.EventDetailView;
import com.duotodo.dto.EventSummaryView;
import com.duotodo.dto.FeedbackView;
import com.duotodo.dto.InteractionRequest;
import com.duotodo.dto.InteractionResult;
import com.duotodo.security.LoginUser;
import com.duotodo.service.EventService;
import com.duotodo.service.FeedbackService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 收件箱接口（监督者视角）。
 */
@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
@Validated
public class EventController {

    private static final int DEFAULT_SIZE = 20;
    private static final int MAX_SIZE = 100;

    private final EventService eventService;
    private final FeedbackService feedbackService;

    /**
     * 我的收件箱。
     */
    @GetMapping
    public R<PageResult<EventSummaryView>> inbox(
            @RequestParam(defaultValue = "true") boolean unread,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_SIZE) int size,
            @AuthenticationPrincipal LoginUser user) {
        return R.ok(eventService.inbox(user.userId(), unread, page, size));
    }

    /**
     * 被监督者收到的「对方回应」：监督者评论过或确认过的事件。
     *
     * <p>它和上面的收件箱是两个视角，同一个页面分两组显示。
     */
    @GetMapping("/feedback")
    public R<List<FeedbackView>> feedback(
            @RequestParam(defaultValue = "50") @Min(1) @Max(MAX_SIZE) int size,
            @AuthenticationPrincipal LoginUser user) {
        return R.ok(feedbackService.feedback(user.userId(), size));
    }

    /**
     * 收件箱角标：待处理（未确认）+ 对方回应未读。
     */
    @GetMapping("/badge")
    public R<BadgeView> badge(@AuthenticationPrincipal LoginUser user) {
        return R.ok(new BadgeView(eventService.pendingCount(user.userId()),
                feedbackService.unreadCount(user.userId())));
    }

    /**
     * 事件详情 —— 目标、打卡心得、评论列表。
     */
    @GetMapping("/{eventId}")
    public R<EventDetailView> detail(@PathVariable Long eventId,
                                     @AuthenticationPrincipal LoginUser user) {
        return R.ok(eventService.detail(user.userId(), eventId));
    }

    /**
     * 标记已读（清红点）。
     */
    @PostMapping("/{eventId}/read")
    public R<Void> markRead(@PathVariable Long eventId,
                            @AuthenticationPrincipal LoginUser user) {
        eventService.markRead(user.userId(), eventId);
        return R.ok();
    }

    /**
     * 评论 + 确认。
     *
     * <p>一次调用同时完成两件事：写一条评论、确认接收后续提醒（授予订阅方 +1 额度）。
     * 确认是**幂等**的：一个事件只能确认一次，重复提交不会重复加额度。
     */
    @PostMapping("/{eventId}/interactions")
    public R<InteractionResult> interact(@PathVariable Long eventId,
                                         @Valid @RequestBody InteractionRequest request,
                                         @AuthenticationPrincipal LoginUser user) {
        return R.ok(eventService.interact(user.userId(), eventId, request.content(),
                Boolean.TRUE.equals(request.grantedDaily())));
    }
}
