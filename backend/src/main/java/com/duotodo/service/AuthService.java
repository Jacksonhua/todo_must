package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.LoginRequest;
import com.duotodo.dto.LoginResponse;
import com.duotodo.dto.UserView;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.security.JwtService;
import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.bean.WxMaJscode2SessionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.chanjar.weixin.common.error.WxErrorException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 登录与当前用户。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String DEFAULT_NICKNAME = "微信用户";

    private final WxMaService wxMaService;
    private final SysUserMapper sysUserMapper;
    private final SessionKeyStore sessionKeyStore;
    private final JwtService jwtService;
    private final AvatarUrlResolver avatarUrlResolver;

    /**
     * 用 wx.login 的临时凭证换 openid，落库用户，签发令牌。
     *
     * <p>同一个 openid 重复登录**不会**重复建用户。
     */
    @Transactional(rollbackFor = Exception.class)
    public LoginResponse login(LoginRequest request) {
        WxMaJscode2SessionResult session = exchangeCode(request.code());
        String openid = session.getOpenid();

        // session_key 只进 Redis，不落库
        sessionKeyStore.save(openid, session.getSessionKey());

        SysUser user = findOrCreate(openid, request.nickname());
        return new LoginResponse(jwtService.issue(user.getId()), user.getId(), user.getNickname(),
                avatarUrlResolver.toAbsolute(user.getAvatarUrl()));
    }

    public UserView currentUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            // 令牌本身有效，但它指向的用户已经不存在（典型场景：重置了开发库）。
            // 这不是"资源不存在"，而是登录态失效 —— 返回 401 让客户端重新登录，
            // 否则客户端会拿着一个永远 404 的幽灵令牌卡死。
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
        return new UserView(user.getId(), user.getNickname(), avatarUrlResolver.toAbsolute(user.getAvatarUrl()));
    }

    private WxMaJscode2SessionResult exchangeCode(String code) {
        WxMaJscode2SessionResult session;
        try {
            session = wxMaService.getUserService().getSessionInfo(code);
        } catch (WxErrorException ex) {
            // 微信侧的 code 无效/已使用/网络异常，对调用方都是"登录失败"
            log.warn("code2Session 失败: {}", ex.getError().getErrorCode());
            throw new BusinessException(ErrorCode.WECHAT_API_ERROR, "微信登录失败");
        }
        if (session == null || session.getOpenid() == null || session.getOpenid().isBlank()) {
            throw new BusinessException(ErrorCode.WECHAT_API_ERROR, "微信登录失败");
        }
        return session;
    }

    private SysUser findOrCreate(String openid, String nickname) {
        SysUser user = sysUserMapper.selectOne(Wrappers.<SysUser>lambdaQuery().eq(SysUser::getOpenid, openid));
        if (user == null) {
            SysUser created = new SysUser();
            created.setOpenid(openid);
            created.setNickname(nickname == null || nickname.isBlank() ? DEFAULT_NICKNAME : nickname);
            created.setAvatarUrl("");
            sysUserMapper.insert(created);
            return created;
        }
        if (nickname != null && !nickname.isBlank() && !nickname.equals(user.getNickname())) {
            user.setNickname(nickname);
            sysUserMapper.updateById(user);
        }
        return user;
    }
}
