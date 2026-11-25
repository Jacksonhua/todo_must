package com.duotodo.controller;

import com.duotodo.common.R;
import com.duotodo.dto.UserProfileRequest;
import com.duotodo.dto.UserView;
import com.duotodo.security.LoginUser;
import com.duotodo.service.AvatarStorage;
import com.duotodo.service.AvatarUrlResolver;
import com.duotodo.service.UserProfileService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 当前用户的资料。
 */
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserProfileService userProfileService;
    private final AvatarStorage avatarStorage;
    private final AvatarUrlResolver avatarUrlResolver;

    /**
     * 更新昵称 / 头像。
     */
    @PostMapping("/profile")
    public R<UserView> updateProfile(@Valid @RequestBody UserProfileRequest request,
                                     @AuthenticationPrincipal LoginUser user) {
        return R.ok(userProfileService.updateProfile(user.userId(), request));
    }

    /**
     * 上传头像 —— 微信的 {@code chooseAvatar} 给的是手机本地临时路径，
     * 必须传上来才能存。
     *
     * <p>返回**绝对地址**：前端拿到什么就能直接塞进 {@code <image src>}，
     * 不用再拼一次域名（拼漏了就是一片空白，而且服务端连请求都收不到）。
     */
    @PostMapping(value = "/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<AvatarUploadView> uploadAvatar(@RequestPart("file") MultipartFile file) {
        return R.ok(new AvatarUploadView(avatarUrlResolver.toAbsolute(avatarStorage.store(file))));
    }

    /**
     * @param url 头像地址（绝对地址，可直接塞进 {@code <image src>}）
     */
    public record AvatarUploadView(String url) {
    }
}
