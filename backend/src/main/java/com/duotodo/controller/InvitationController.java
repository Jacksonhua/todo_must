package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.CreateInvitationRequest;
import com.duotodo.dto.InvitationCodeView;
import com.duotodo.dto.InvitationView;
import com.duotodo.security.LoginUser;
import com.duotodo.service.InvitationService;
import jakarta.validation.Valid;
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

    /**
     * 生成邀请码。当前登录用户就是**被监督者** —— 关系是有向的。
     */
    @PostMapping("/relations/invitations")
    public R<InvitationCodeView> create(@AuthenticationPrincipal LoginUser user,
                                        @Valid @RequestBody CreateInvitationRequest request) {
        return R.ok(invitationService.create(user.userId(), request.title()));
    }

    /**
     * 查邀请码详情 —— 分享卡片落地页用。
     */
    @GetMapping("/invitations/{code}")
    public R<InvitationView> find(@PathVariable String code) {
        return R.ok(invitationService.find(code));
    }
}
