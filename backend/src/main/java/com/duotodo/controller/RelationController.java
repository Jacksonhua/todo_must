package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.security.LoginUser;
import com.duotodo.service.RelationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
public class RelationController {

    private final RelationService relationService;

    /**
     * 解散关系 / 停止监督。任一方都可以调用。
     */
    @DeleteMapping("/{supervisedId}/{supervisorId}")
    public R<Void> dissolve(@PathVariable Long supervisedId, @PathVariable Long supervisorId,
                            @AuthenticationPrincipal LoginUser user) {
        relationService.dissolve(user.userId(), supervisedId, supervisorId);
        return R.ok();
    }
}
