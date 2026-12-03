package com.duotodo.service;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.UserProfileRequest;
import com.duotodo.dto.UserView;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 当前用户的资料：昵称与头像。
 */
@Service
@RequiredArgsConstructor
public class UserProfileService {

    private final SysUserMapper sysUserMapper;
    private final AppProperties appProperties;
    private final AvatarUrlResolver avatarUrlResolver;

    @Transactional(rollbackFor = Exception.class)
    public UserView updateProfile(Long userId, UserProfileRequest request) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            // 同 AuthService#currentUser：用户没了 = 登录态失效，不是 404
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }

        if (request.nickname() != null && !request.nickname().isBlank()) {
            user.setNickname(request.nickname().trim());
        }
        if (request.avatarUrl() != null && !request.avatarUrl().isBlank()) {
            // 上传接口返回的是相对路径，但老版本/外部调用可能回传绝对地址 ——
            // 先还原成相对路径再校验，否则换个域名（内网 IP → 正式域名）库里的地址就全废了
            String relative = avatarUrlResolver.toRelative(request.avatarUrl());
            // 头像路径必须是我们自己发出去的（/uploads/ 开头）——
            // 否则客户端可以塞任意 URL 进来
            if (!relative.startsWith(appProperties.getUpload().getUrlPrefix()) || relative.contains("..")) {
                throw new BusinessException(ErrorCode.AVATAR_PATH_INVALID);
            }
            user.setAvatarUrl(relative);
        }

        sysUserMapper.updateById(user);
        return new UserView(user.getId(), user.getNickname(), avatarUrlResolver.toPath(user.getAvatarUrl()));
    }
}
