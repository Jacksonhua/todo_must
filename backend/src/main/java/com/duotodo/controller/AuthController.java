package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.LoginRequest;
import com.duotodo.dto.LoginResponse;
import com.duotodo.dto.UserView;
import com.duotodo.security.LoginUser;
import com.duotodo.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口。
 */
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public R<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return R.ok(authService.login(request));
    }

    @GetMapping("/me")
    public R<UserView> me(@AuthenticationPrincipal LoginUser user) {
        return R.ok(authService.currentUser(user.userId()));
    }
}
