package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.MyRelationsView;
import com.duotodo.security.LoginUser;
import com.duotodo.service.RelationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 与"我"有关的接口。
 */
@RestController
@RequestMapping("/api/v1/me")
@RequiredArgsConstructor
public class MeController {

    private final RelationService relationService;

    /**
     * 我参与的所有关系 —— 首页数据源。
     */
    @GetMapping("/relations")
    public R<MyRelationsView> relations(@AuthenticationPrincipal LoginUser user) {
        return R.ok(relationService.listMyRelations(user.userId()));
    }
}
