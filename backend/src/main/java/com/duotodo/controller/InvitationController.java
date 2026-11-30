package com.duotodo.controller;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ClientIp;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.R;
import com.duotodo.dto.AcceptInvitationRequest;
import com.duotodo.dto.CreateInvitationRequest;
import com.duotodo.dto.InvitationCodeView;
import com.duotodo.dto.InvitationView;
import com.duotodo.dto.RelationView;
import com.duotodo.security.LoginUser;
import com.duotodo.service.InvitationService;
import com.duotodo.service.RateLimiter;
import com.duotodo.service.RelationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 邀请码接口。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;
    private final RelationService relationService;
    private final RateLimiter rateLimiter;
    private final AppProperties appProperties;

    /**
     * 生成邀请码。当前登录用户就是**被监督者** —— 关系是有向的。
     */
    @PostMapping("/relations/invitations")
    public R<InvitationCodeView> create(@AuthenticationPrincipal LoginUser user,
                                        @Valid @RequestBody CreateInvitationRequest request) {
        return R.ok(invitationService.create(user.userId(), request.title(), request.items(),
                Boolean.TRUE.equals(request.grantedDaily()),
                Boolean.TRUE.equals(request.grantedBreak())));
    }

    /**
     * 查邀请码详情 —— 分享卡片落地页用。
     *
     * <p>带上当前用户：已经接受过的人再点同一个码，不回「已被用过」，而是 {@code joined = true}。
     */
    @GetMapping("/invitations/{code}")
    public R<InvitationView> find(@PathVariable String code, @AuthenticationPrincipal LoginUser user) {
        return R.ok(invitationService.find(code, user.userId()));
    }

    /**
     * 接受邀请：建立关系 + 创建初始目标 + 按授权给监督者加额度。
     *
     * <p>前端应在这一次点击里先调 {@code wx.requestSubscribeMessage}，
     * 再把结果作为 {@code grantedDaily} / {@code grantedBreak} 带上来。
     */
    @PostMapping("/invitations/{code}/accept")
    public R<RelationView> accept(@PathVariable String code,
                                  @Valid @RequestBody AcceptInvitationRequest request,
                                  @AuthenticationPrincipal LoginUser user,
                                  HttpServletRequest httpRequest) {
        // 防连续枚举邀请码：同一 IP + 同一邀请码 限流
        AppProperties.RateLimit limit = appProperties.getRateLimit();
        if (!rateLimiter.tryAcquire("invite:" + ClientIp.of(httpRequest) + ":" + code,
                limit.getInvitationLimit(), Duration.ofSeconds(limit.getInvitationWindowSeconds()))) {
            throw new BusinessException(ErrorCode.RATE_LIMITED);
        }
        return R.ok(relationService.accept(user.userId(), code,
                Boolean.TRUE.equals(request.grantedDaily()),
                Boolean.TRUE.equals(request.grantedBreak())));
    }
}
